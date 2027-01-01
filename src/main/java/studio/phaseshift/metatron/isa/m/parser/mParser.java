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

package studio.phaseshift.metatron.isa.m.parser;

import org.petitparser.context.Context;
import org.petitparser.context.Failure;
import org.petitparser.context.ParseError;
import org.petitparser.context.Result;
import org.petitparser.context.Token;
import org.petitparser.parser.Parser;
import org.petitparser.parser.combinators.ChoiceParser;
import org.petitparser.parser.combinators.OptionalParser;
import org.petitparser.parser.combinators.SequenceParser;
import org.petitparser.parser.combinators.SettableParser;
import org.petitparser.parser.primitive.CharacterParser;
import org.petitparser.utils.FailureJoiner;
import studio.phaseshift.metatron.Tokens;
import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.Sugar;
import studio.phaseshift.metatron.isa.m.mInstSet;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.math.cat.catInstSet;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.GraphittyLogger;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.*;
import studio.phaseshift.metatron.util.MTronException;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.petitparser.parser.primitive.CharacterParser.any;
import static org.petitparser.parser.primitive.CharacterParser.anyOf;
import static org.petitparser.parser.primitive.CharacterParser.digit;
import static org.petitparser.parser.primitive.CharacterParser.noneOf;
import static org.petitparser.parser.primitive.CharacterParser.of;
import static org.petitparser.parser.primitive.CharacterParser.word;
import static org.petitparser.parser.primitive.StringParser.of;
import static studio.phaseshift.metatron.Tokens.NOOBJ_TID;
import static studio.phaseshift.metatron.Tokens.SUGAR;
import static studio.phaseshift.metatron.furi.fURI.Singleton.*;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.and_;
import static studio.phaseshift.metatron.isa.m.parser.mFluent.StartLess.or_;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBool.bool;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instB;
import static studio.phaseshift.metatron.isa.m.type.impl.MInt.jnt;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRecSingle.single;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableList;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;
import static studio.phaseshift.metatron.util.Tuple.Triplet;

public class mParser {

    private static final ThreadLocal<UnaryOperator<fURI>> SOURCE_PREFIX = new ThreadLocal<>();

    private static final GraphittyLogger LOG = Graphitty.log(mParser.class);

    /**
     * The choice failure that got the farthest.  The child that came closest
     * to succeeding is where the attempt died, so its failure — position
     * and message (labeled or not) — is what survives to the reporter,
     * instead of the arbitrary last branch's.
     * Declared before the static parser build so the initializers see a
     * live joiner.
     */
    /**
     * Every expectation label the grammar declares (see {@link #labeled}). Declared before the
     * static rule build: fields initialize in textual order, and the rules register their labels
     * as they are built.
     */
    private static final Set<String> LABELS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * The closers are labels too, but they say only "this token was expected here". When a closer and
     * a declared expectation fail at the same offset, the expectation is the real explanation
     * ("a value for the query parameter"), so the join below prefers it.
     */
    private static final Set<String> CLOSERS = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static final FailureJoiner FURTHEST = (final Failure a, final Failure b) -> {
        if (a.getPosition() != b.getPosition()) return a.getPosition() > b.getPosition() ? a : b;
        final boolean aExpectation = LABELS.contains(a.getMessage()) && !CLOSERS.contains(a.getMessage());
        final boolean bExpectation = LABELS.contains(b.getMessage()) && !CLOSERS.contains(b.getMessage());
        if (aExpectation != bExpectation) return aExpectation ? a : b;
        return a;
    };
    /**
     * What may follow a complete expression: another obj — which includes noobj, so it also covers
     * the source ending here. Stated as the expectation rather than as a token.
     */
    private static final String EXPECTED_OBJ = "expected an obj";

    private static final SettableParser obj_parser = new MemoizedSettableParser();
    private static final SettableParser obj_no_code_parser = new MemoizedSettableParser();
    private static final SettableParser obj_no_call_parser = new MemoizedSettableParser();
    private static final SettableParser lst_parser = new MemoizedSettableParser();
    private static final SettableParser rec_parser = new MemoizedSettableParser();
    private static final SettableParser rec_value_parser = new MemoizedSettableParser();
    public static final SettableParser inst_parser = new MemoizedSettableParser();
    private static final SettableParser rel_parser = new MemoizedSettableParser();
    private static final SettableParser obj_rel_back_parser = new MemoizedSettableParser();
    private static final SettableParser obj_rel_back_parser2 = SettableParser.undefined();
    private static final SettableParser and_or_parser = new MemoizedSettableParser();
    // private static final SettableParser branch_parser = SettableParser.undefined();
    // Space-aware operator parsing:
    // Sugars defined with spaces (e.g., " * ") require those spaces in the source code.
    // Sugars without spaces (e.g., "*") are space-insensitive (use .trim()).
    // This allows: *x → from(x) and x * y → x.mult(y) to coexist.
    // ONE PARSER PER SUGAR, keyed by what the sugar IS (its tokens, position, inst chain and arity). An ISA's sugars
    // are registered every time it is constructed (AbstractInstSet) or mounted (InstSet.mount) — every boot re-imports
    // /m, and a test fixture builds an ISA per row — and a generated parser is a fresh object each time, so a set of
    // parsers (identity equality) grew without bound in a long-lived JVM. Re-registering a sugar is a no-op: the first
    // registration keeps its place, and with it its precedence.
    private static final Map<SugarKey, Parser> PARSERS = new LinkedHashMap<>();

    private record SugarKey(String start, String end, Sugar.Position position, List<fURI> chain, int arity) {
        static SugarKey of(final Sugar sugar) {
            return new SugarKey(sugar.getStartToken(), sugar.getEndToken(), sugar.getPosition(), sugar.getInstChain(),
                                sugar.getArgCount());
        }
    }

    // THE SUGARS ARE ONE SETTABLE CHOICE that every addSugar re-sets, so a sugar an ISA registers when it is
    // constructed or mounted parses at once. It was a choice built once in the static block, and the grammar captures
    // this parser when it is built, so only mInstSet's and catInstSet's sugars ever parsed. The packrat cache is per
    // parse run (PARSE_GENERATION), so a choice re-set between runs is never read stale.
    private static final SettableParser sugar_parser = SettableParser.undefined();
    // m_call_prefix has already consumed the left operand when it reaches a queried infix.
    private static final SettableParser queried_infix_tail = SettableParser.undefined();
    private static final ThreadLocal<Parser> declaredInfix = new ThreadLocal<>();
    private static final ThreadLocal<DeclaredInfix> infixCache = new ThreadLocal<>();

    // Keep one grammar per parsing thread without keeping a popped machine alive. Two instruction sets may
    // share a version through an inherited declaration, so compare the instruction set itself as well.
    private record DeclaredInfix(WeakReference<InstSet> instset, long version, Set<String> tokens, Parser parser) {
    }

    private static DeclaredInfix declaredInfix(final InstSet instset) {
        final long version = instset.version();
        final DeclaredInfix cached = infixCache.get();
        if (cached != null && cached.instset().refersTo(instset) && cached.version() == version) return cached;
        final Map<String, Parser> infix = new LinkedHashMap<>();
        for (final InstSet isa : instset.members()) {
            for (final Sugar sugar : Sugar.declared(isa.atDirect(uri(SUGAR)))) {
                final fURI tid = sugar.getInstChain().getFirst();
                infix.computeIfAbsent(sugar.getStartToken(), token ->
                        seq(of(token).seq(CharacterParser.whitespace().plus()).trim(),
                            choice(m_paren_wrap(m_call_prefix(START_INST_TID), true), obj_no_code_parser))
                                .map(t -> (UnaryOperator<Obj>) lhs -> instB(tid, lst(mParser.laidArgsOf(tid, lhs, pick(t, 1))))));
            }
        }
        final Parser parser = infix.isEmpty() ? null : choice(infix.values().toArray(new Parser[0]));
        final DeclaredInfix grammar = new DeclaredInfix(new WeakReference<>(instset), version, Set.copyOf(infix.keySet()), parser);
        infixCache.set(grammar);
        return grammar;
    }

    /**
     * THE READ IN PROGRESS: the source a literal's location is read from, and whether the read constructs what it reads
     * ({@link #parseValue}) or leaves a literal for the instruction that takes it ({@link #parse}). A rule run outside
     * either (a source header, {@link #m_source_header()}) reads a value, as every read did before.
     */
    private static final ScopedValue<Read> READ = ScopedValue.newInstance();

    private record Read(Prepared source, boolean value) {
    }
    private static final Parser declaredInfixTail = new Parser() {
        @Override
        public Result parseOn(final Context context) {
            final Parser parser = declaredInfix.get();
            return null == parser ? context.failure("expected an instruction set's infix sugar") :
                    parser.parseOn(context);
        }

        @Override
        public Parser copy() {
            return this;
        }
    };
    private static Parser cachedExpressionParser = null;

    //
    // Future: watchdog timer for exponential-backtracking detection
    //
    // The three existing guards catch structural loops (zero-progress spins,
    // iteration-cap violations, and stack overflow from left recursion).  They
    // do NOT catch the case where a single parse() call makes incremental progress
    // but traverses a combinatorially large search space — chewing CPU for
    // minutes without truly looping.
    //
    // Implementation sketch:
    //
    //   - A daemon ScheduledExecutorService with one thread.
    //   - parse() records its start time in a
    //     ThreadLocal<Long> before entering the parser.
    //   - The watchdog fires every ~500 ms, traversals all live parse threads via
    //     Thread.getAllStackTraces(), checks elapsed time, and calls
    //     Thread.interrupt() on any thread that exceeds a configurable
    //     PARSE_TIMEOUT_MS threshold (default 0 = disabled).
    //   - The parse() guard block already catches StackOverflowError; it would
    //     additionally check Thread.interrupted() after PetitParser returns and
    //     throw a "PARSER TIMEOUT" MTronException if set.
    //
    //   Caveat: PetitParser does not check Thread.interrupted() internally, so
    //   the timeout only takes effect after the current parser combinator
    //   returns.  For true preemption we'd need to run the parse in a separate
    //   thread and Thread.stop() it (deprecated/unsafe) or fork a subprocess.
    //   The watchdog approach is "best effort" — it bounds the post-mortem
    //   delay rather than preempting a runaway parse mid-flight.
    //

    /**
     * THE BARE-URI CHARACTERS. {@code @} is DELIBERATELY ABSENT: it is the vid postfix separator, and while it was
     * in this set a bare uri swallowed the {@code @} of its own vid — {@code /wire/noobj@<tag>} read back as ONE uri
     * whose value ended in {@code @}, so an addressed uri could not survive a round trip at all. A uri that really
     * carries an {@code @} (user-info in an authority, {@code user@host}) is written wrapped — the brackets read it
     * ({@link #BRACKETED_URI_CHAR}) — so the two written forms stay distinguishable. (Temporary: when user-info is used for real, the
     * postfix needs a delimiter that is unambiguous in both positions.)
     */
    private static final String REDUCED_FURI_CHARS = "~/%$!#_-+:*";

    private static final String FULL_FURI_CHARS = REDUCED_FURI_CHARS + ". @";
    private static final String QMAP_VALUE_CHARS = FULL_FURI_CHARS + "\"\\'";
    // a bracketed value is a set, and a set's members may be counted: a place set's demand, ?place=[{2}//a,//b] (Marko,
    // 2026-11-24). A bracketed uri (<scheme://…>) stays out: the query is the uri's own
    private static final String QMAP_POLY_VALUE_CHARS = QMAP_VALUE_CHARS + ">,={}";

    /**
     * A BRACKETED URI READS ANY CHARACTER BUT A CONTROL AND THE URI'S OWN DELIMITERS (Marko, 2026-12-25): {@code >} closes
     * it, braces hold a branch or a coefficient, square brackets a poly, and {@code ?} and {@code &} a query. So data
     * holding an en dash, a parenthesis or a letter outside the BMP reads back as the writer brackets it
     * ({@code <Robertson–Seymour_theorem>}), and a {@code -} before the closing {@code >} is data, as no write arrow
     * stands inside the brackets.
     */
    private static final Parser BRACKETED_URI_CHAR =
            CharacterParser.of(c -> !Character.isISOControl(c) && "<>{}[]?&".indexOf(c) < 0, "a uri character");

    /**
     * Whether a bare uri reads {@code c} as its own character: a letter or digit ({@code word()}) or a bare-uri
     * character. The writer brackets a uri whose data holds any other ({@code ObjmtronSerializer.requiresQuoting}).
     */
    public static boolean bareUriChar(final char c) {
        return Character.isLetterOrDigit(c) || REDUCED_FURI_CHARS.indexOf(c) >= 0;
    }

    // Each sugar embeds these grammar rules. Share their parser nodes; they read the current parse context on use.
    private static final class FuriRules {
        private static final Parser POLY_ELEMENT = m_furi(REDUCED_FURI_CHARS, false, true, false);
        // a bracket entry that leads with a branch, read as its quoted form is (m_furi_poly_type)
        private static final Parser POLY_SLOT = seq(m_furi_branch_literal().and(),
                                                    m_furi_internal(m_furi_character(REDUCED_FURI_CHARS), false, true, false, true));
        private static final Parser SIGNATURE_SIDE = m_furi(REDUCED_FURI_CHARS, true, true, false);
        private static final Parser QUERY = m_furi_query();
        // In <GVR0??> the second question mark is a query key. Outside brackets it can start a sugar.
        private static final Parser BRACKETED_QUERY = m_furi_query(word().or(anyOf("+#_-?")).plus(), true);
        private static final Parser ADDRESS = m_furi(REDUCED_FURI_CHARS, true, true, true);
        // A TYPE IS NEVER NAMED WITH A ~ (Marko, 2026-12-23): ~ is the frame, so *~::a/b is no type *~ before :: but
        // the dereference of ~::a/b, where a rel's or a code's type could lead too
        private static final Parser TYPE = m_furi(REDUCED_FURI_CHARS.replace("~", ""), true, true, true);
        private static final Parser URI_VALUE = m_furi(REDUCED_FURI_CHARS, true, true, true, true);
        private static final Parser VID_POSTFIX = m_vid_postfix();
    }

    static {
        LABELS.add(EXPECTED_OBJ);
        new mInstSet().sugars().forEach(mParser::addSugar);
        new catInstSet().sugars().forEach(mParser::addSugar);
        // Initialize all parsers first
        // A TYPED ARROW NAMES ITS TYPE AS A TYPE DOES, {span}type{point} (Marko, 2026-12-09): {-1}created::(lop=>marko)
        // is an arrow of created's converse, the span its label's power, as the writer prints the tid, and
        // created{-1}::(lop=>marko) is the arrow's point, its additive inverse. A coefficient with no type after it is
        // the point, {-1}(a=>b). A coefficient after the closing parenthesis is the relation value's span.
        // A TYPE BINDS TIGHTER THAN A RELATION (Marko, 2026-12-27): a prefix before a bare relation is its domain's, so
        // T::a=>b is (T::a)=>b, knows::T=>_ relates the type knows::T to _, and V::T=>E::T=>V::T is V::T=>(E::T=>V::T),
        // a type or a rec before => being a relation's domain wherever an obj is read. A relation's own type and point
        // are written before its parentheses, T::(a=>b) and {2}(a=>b), and a domain reads them too: T::(a=>b)=>c is
        // (T::(a=>b))=>c, where an instruction name before :: read T::(a=>b) as the call T(a=>b)
        final Parser ends = seq(obj_rel_back_parser, of("=>").trim(), m_obj());
        // a relation's type is a type, its point checked as a type literal's is (TypeCoefficientParser): read before
        // the type rule, knows{5,2}::(a=>b) would take the point as {1}
        final Parser relType = choice(new TypeCoefficientParser(m_type_prefix(null)), m_type_prefix(Tokens.REL_TID));
        // ITS VID FOLLOWS THEM, as every literal's does: (a=>b)@x is the relation at x, which the writers write
        // wherever a relation carries one, where the @ after a group read as the at sugar
        final Parser typedRel = seq(relType, m_paren_wrap(ends, true), opt(m_furi_coefficient(), null),
                                    FuriRules.VID_POSTFIX, of('{').not())
                .token().map((Token token) -> {
                    final List<?> t = token.getValue();
                    final List<?> pair = pick(t, 1);
                    final fURI tid = pick(t, 0);
                    final fURI vid = pick(t, 3);
                    return rel(pick(pair, 0), pick(pair, 2),
                               proto(null == pick(t, 2) ? tid : tid.s(coefficientOrOne(pick(t, 2))), vid, token), vid);
                });
        rel_parser.set(choice(seq(typedRel, of("=>").not()).pick(0),
                              ends.map(pair -> rel(pick(pair, 0), pick(pair, 2), Tokens.REL_TID, null))));
        final Parser groupedRel = choice(typedRel, m_paren_wrap(m_rel(), true));
        obj_no_call_parser.set(
                choice(m_comment(), m_type(), m_rec(), groupedRel, m_fail(), m_noobj(), m_bytes(),
                       m_bool(), m_real(), m_int(), m_str(), m_lst(), m_uri(), m_objs()));
        obj_no_code_parser.set(
                choice(m_comment(), m_rel(), m_type(), m_rec(), m_fail(), m_noobj(), m_bytes(), m_bool(), m_real(),
                       m_int(), m_str(), m_lst(), m_inst(), m_uri(), m_objs()));
        obj_parser.set(
                choice(m_comment(), m_rel(), m_type(), m_rec(), m_fail(), m_noobj(), m_bytes(), m_bool(), m_real(),
                       m_int(), m_str(), m_code(), inst_parser, m_lst(), m_uri(), m_objs()));
        obj_rel_back_parser.set(
                choice(m_comment(), m_type(), m_rec(), groupedRel, m_fail(), m_noobj(), m_bytes(),
                       m_bool(), m_real(), m_int(), m_str(), m_code(), m_lst(), m_uri(), m_objs()));
        obj_rel_back_parser2.set(
                choice(m_comment(), m_type(), m_rec(), groupedRel, m_fail(), m_noobj(), m_bytes(),
                       m_bool(), m_real(), m_int(), m_str(), m_inst(), m_lst(), m_uri(), m_objs()));
        // a lst is the axis a value's span unfolds along (Lst.Helper.laid): the literal [3{2}] is [3,3]. A SPAN AFTER A
        // LST IS ITS POWER in the word ring (Marko, 2026-11-25, Lst.Helper.power), realized here as a rec's is:
        // [1,2]{2} is [1,2,1,2], {-1} the converse, a range the sum of its powers. The prefix's tid and the vid go on
        // the power, so a point before the brackets counts copies of the whole power, and the zero stays the zero
        lst_parser.set(seq(m_type_prefix(Tokens.LST_TID), of('[').trim(),
                           labeled(lst_internal(), "an lst entry — a value, or an inst"),
                           labeledCloser(of(']').trim(), "']' to close the lst"), opt(m_furi_coefficient(), null),
                           FuriRules.VID_POSTFIX).token().map((Token token) -> {
            final List<?> t = token.getValue();
            final List<Obj> entries = Lst.Helper.laid(pick(t, 2));
            final fURI tid = proto(pick(t, 0), pick(t, 5), token);
            if (null == pick(t, 4)) return new MLst(entries, tid, pick(t, 5));
            final Lst power = Lst.Helper.power(lst(entries), cInt.of(mParser.<String>pick(t, 4)));
            return power.isNoObj() ? power : new MLst(power.lstValue(), tid, pick(t, 5));
        }));

        // A SPAN AFTER A REC IS ITS POWER under the traversal join (Marko, 2026-11-24, Rec.Helper.power), realized here as a
        // uri's is in m_uri: [a=>b,b=>c]{2} is [a=>[b=>c]], {-1} the converse, a range or {+} the sum of its powers.
        // The prefix's tid and the vid go on the power, so a point before the brackets counts copies of the whole power
        // A CHAIN IN A REC IS A WALK OF RECS (Marko, 2026-12-19): inside [ ] an arrow is a rec's, so a value written as a
        // bare chain is recs of one key each, [a=>b=>c=>d] is [a=>[b=>[c=>d]]], and so is a bare arrow in the bag that
        // closes a value, [marko=>{josh=>lop}] is [marko=>[josh=>lop]]. Parentheses make a rel: [a=>(b=>c)] holds the
        // rel b=>c, as a=>b=>c and (a=>b=>c) outside a rec are the rel a=>(b=>c). A typed or pointed rel is wrapped
        // already ({2}(b=>c), created::(b=>c)), and a bag is read in the rec's context only where it closes the value,
        // so the count in [a=>{2}b] is still a count
        rec_value_parser.set(choice(
                seq(obj_rel_back_parser, of("=>").trim(), rec_value_parser).map(t -> single(pick(t, 0), pick(t, 2))),
                seq(of('{').trim(), rec_value_parser.separatedBy(of(',').trim()), of('}').trim(),
                    choice(of(','), of(']'), of('}')).trim().and())
                        .map(t -> objs(((List) pick(t, 1)).stream().filter(x -> x instanceof Obj).toList())),
                m_call_prefix(MAP_INST_TID)));
        rec_parser.set(seq(m_type_prefix(Tokens.REC_TID), of('[').trim(),
                           labeled(rec_internal(obj_rel_back_parser, rec_value_parser),
                                   "a poly entry (a lst or a rec) — a value, key=>value, ',' or ']'"),
                           labeledCloser(of(']').trim(), "']' to close the rec"), opt(m_furi_coefficient(), null),
                           FuriRules.VID_POSTFIX).token().trim().map((Token token) -> {
            final List<?> t = token.getValue();
            final fURI tid = proto(pick(t, 0), pick(t, 5), token);
            if (null == pick(t, 4)) return rec((Map<Obj, Obj>) pick(t, 2), tid, pick(t, 5));
            final Rec power = Rec.Helper.power(rec((Map<Obj, Obj>) pick(t, 2)), cInt.of(mParser.<String>pick(t, 4)))
                    .tid(tid);
            return null == pick(t, 5) ? power : power.vid(mParser.<fURI>pick(t, 5));
        }));
        inst_parser.set(choice(m_inst_b(), m_inst_c()));
        and_or_parser.set(seq(m_obj(), choice(of("||").trim(), of("&&").trim()), m_obj()).map(t -> {
            final Obj lhs = pick(t, 0);
            final Obj rhs = pick(t, 2);
            final String op = pick(t, 1).toString();
            return (op.equals("||") ? or_(lhs, rhs) : and_(lhs, rhs)).tryToInst();
        }));

        // Core expression parser (without .end()) — reusable for multi-statement parsing
        cachedExpressionParser = seq(m_comment().star(), choice(m_call_prefix(START_INST_TID), m_obj(false)),
                                     opt(m_comment().trim(), null)).map(t -> {
            final Obj x = pick(t, 1);
            return null == x ? noobj() : x;
        });

        // A source is a sequence of expressions, and ';' does NOT separate them in the
        // grammar — it is a prefix sugar for end() (mInstSet: Sugar.prefix(";", ...)), so the
        // expression that precedes it consumes it and the statement boundary is already
        // decided by the time the expression returns. There is therefore nothing here for a
        // rule to own: the traversal over expressions in parse() IS the source rule,
        // and it stays a traversal only until ';' becomes a separator token rather than an
        // expression.
    }

    /**
     * Register {@code sugar}'s parser, once: the parsers registered so far, in registration order. A sugar already
     * registered (the same tokens, position, inst chain and arity) is not registered again.
     */
    public static synchronized Collection<Parser> addSugar(final Sugar sugar) {
        final SugarKey key = SugarKey.of(sugar);
        if (PARSERS.containsKey(key)) return Collections.unmodifiableCollection(PARSERS.values());
        final String startToken = sugar.getStartToken();
        final String endToken = sugar.getEndToken();

        // Check if the sugar definition has spaces (space-aware)
        final boolean startHasLeadingSpace = startToken.startsWith(" ");
        final boolean startHasTrailingSpace = startToken.endsWith(" ");
        final String trimmedStart = startToken.trim();

        if (sugar.getPosition() == Sugar.Position.INFIX) {
            final Parser tail = infix_tail(key, false);
            PARSERS.put(key, with_infix_tail(m_obj_no_sugar(), tail));
            queried_infix_tail.set(choice(PARSERS.keySet().stream().filter(k -> k.position() == Sugar.Position.INFIX)
                                                  .map(k -> infix_tail(k, true)).toList()));
        } else if (startHasLeadingSpace || startHasTrailingSpace) {
            PARSERS.put(key, generate_space_aware_sugar_parser(sugar.getInstChain(), trimmedStart, startHasLeadingSpace,
                                                               startHasTrailingSpace, sugar.getArgCount(), endToken));
        } else {
            // Standard space-insensitive sugar (uses .trim())
            final Parser parser = generate_sugar_parser(sugar.getInstChain(), of(startToken), sugar.getArgCount(),
                                                        null == endToken ? null : of(endToken));
            // A PREFIX SUGAR'S LEADING COEFFICIENT IS ITS SPAN, as a named instruction's is (Marko, 2026-11-10: read
            // left to right, greedy until a syntax error, and 2026-11-19: every sugar but the stream ops): {2}*a is
            // {2}from(a), the run from(a).from(a), and {0,3}>> is {0,3}rshift(), a run of the scatter. '*' is a
            // bare-uri char, so without this the uri *a took the coefficient as its point. A coefficient glued to the
            // sugar (no dot) is the span; a dot separates two instructions, so {0,3}.>> writes the branch the sugar
            // follows. The stream ops -<, >- and -<| read their lhs AS that brace ({1,2}-<[...]), so they keep it. A
            // brace right after a value is the value's own span (m_value_span), read before any sugar, so 3{1,2}?>5 is
            // 3{1,2}.is(gt(5)). A ';' TAKES NO SPAN: it ends the statement before it, so the brace before it is that
            // statement's own: the stream x -> {1,2}; *x writes, or the span of the value it follows, x -> 3{1,2};
            // being x.ref(3{1,2}). As the end()'s span, {1,2} lost the write (Marko, 2026-12-28: "it thinks {1,2} is a
            // coefficient range").
            final fURI head = sugar.getInstChain().getFirst();
            final boolean leadingSpan = sugar.getPosition() == Sugar.Position.PREFIX && !SPLIT_INST_TID.equals(head) &&
                    !MERGE_INST_TID.equals(head) && !CHOOSE_INST_TID.equals(head) && !END_INST_TID.equals(head);
            PARSERS.put(key, !leadingSpan ? parser : seq(opt(m_furi_coefficient(), null), parser).map(t -> {
                final Inst inst = pick(t, 1);
                return null == pick(t, 0) ? inst : inst.tid(inst.tid().s(coefficientOrOne(pick(t, 0))));
            }));
        }
        sugar_parser.set(choice(PARSERS.values().toArray(new Parser[0])));
        return Collections.unmodifiableCollection(PARSERS.values());
    }

    private static Parser infix_tail(final SugarKey key, final boolean queried) {
        final String token = key.start().trim();
        return seq(of(token).trim(), queried ? sugar_call_query(false) : of(""),
                   labeled(m_obj(), "a right operand after '%s'".formatted(token))).map(t -> (UnaryOperator<Obj>) lhs -> {
            final Obj rhs = pick(t, 2);
            Obj current = lhs;
            for (int i = 0; i < key.chain().size(); i++) {
                final fURI tid = key.chain().get(i);
                final Inst inst = instB(queried && i == 0 ? tid.qString(pick(t, 1)) : tid,
                                        lst(mParser.laidArgsOf(tid, current, rhs)));
                current = queried ? Inst.Helper.fullSignature(inst) : inst;
            }
            return current;
        });
    }

    private static Parser with_infix_tail(final Parser operand, final Parser tail) {
        return seq(operand, tail).map(
                t -> null == pick(t, 1) ? pick(t, 0) : mParser.<UnaryOperator<Obj>>pick(t, 1).apply(pick(t, 0)));
    }

    private static Parser declared_infix_expression(final Parser operand) {
        return seq(operand, declaredInfixTail.star()).map(t -> {
            Obj value = pick(t, 0);
            for (final UnaryOperator<Obj> tail : mParser.<List<UnaryOperator<Obj>>>pick(t, 1))
                value = tail.apply(value);
            return value;
        });
    }

    private static Parser generate_space_aware_sugar_parser(final List<fURI> instChain, final String token,
                                                            final boolean requireLeadingSpace, final boolean requireTrailingSpace, final int argCount,
                                                            final String endToken) {

        // Build the token parser with space requirements
        Parser tokenParser = of(token);
        if (requireLeadingSpace) {
            tokenParser = seq(CharacterParser.whitespace().plus(), tokenParser).map(t -> pick(t, 1));
        }
        if (requireTrailingSpace) {
            tokenParser = seq(tokenParser, CharacterParser.whitespace().plus()).map(t -> pick(t, 0));
        }

        // Generate the sugar parser with the space-aware token
        return generate_sugar_parser(instChain, tokenParser, argCount, null == endToken ? null : of(endToken));
    }

    public static Parser m_inst_b() {
        return m_inst_b(m_inst_furi());
    }

    private static Parser m_inst_b(final Parser tid) {
        return seq(tid, // 0 inst_tid
                   seq(of('(').trim(),
                       choice(rec_internal(obj_rel_back_parser, m_call_prefix(MAP_INST_TID)), lst_internal(),
                              of("")).trim(), labeledCloser(of(')').trim(), "')' to close the inst args"),
                       of('{').not()).pick(1), // 1 inst_args
                   FuriRules.VID_POSTFIX) //  inst_code
                // inst_seed []
                .map(t -> {
                    final Inst temp = (Inst) new MInst(Triplet.with(pick(t, 1).equals("") ? lst() :
                                                                            pick(t, 1) instanceof List ? lst(mParser.laidArgs(pick(t, 0), pick(t, 1))) :
                                                                                    rec(mParser.<Map<Obj, Obj>>pick(t, 1)), null,
                                                                    noobj()), // todo: encode seed in parser
                                                       pick(t, 0), pick(t, 2));
                    // THE FULL SIGNATURE IS ONE RULE (Inst.Helper.fullSignature): the parser completes the contract it
                    // just parsed, and the nested-element guard there keeps an unrepresentable tid from being built
                    return Inst.Helper.fullSignature(temp);
                });
    }

    /**
     * AN INSTRUCTION'S ARGUMENTS ARE A LST, so a token's span lays argument positions as it lays a lst's indices
     * (Marko, 2026-11-17 for values, 2026-11-18 for types): {@code 1.xxx(2{2})} is {@code 1.xxx(2,2)}, and
     * {@code 1.isa({4}int::T)} is {@code 1.isa(int::T,int::T,int::T,int::T)}, which isa reads as {@code 1.isa(int::T)},
     * extra arguments being dropped. A sugar is the call it stands for, so its arguments lay too: {@code 1?{4}int::T}
     * is that isa. AN INSTRUCTION'S SPAN IS ITS OWN (Marko, 2026-12-03): its axis is code, so {@code 1.map({2}plus(1))}
     * maps {@code plus(1).plus(1)} ({@link Lst.Helper#laid}). A rec of named arguments has no axis and keeps the span
     * curled. Three instructions keep their arguments curled. Two take no positions but a stream, which has no axis:
     * {@code start}'s arguments are the stream it emits, so {@code start(2{3})} keeps its span, and {@code branch}'s are
     * the terms of its sum ({@code {a,b}}, the ring's +). A BRANCH STAYS CURLED (Marko, 2026-11-18): its terms are meant
     * to be computed by another processor, a thread or another machine, so a span there is the generator that processor
     * unrolls; laying it here would generate the data locally and ship the data across the wire instead of the
     * generator. And {@code ref} (the {@code ->} sugar) writes its argument as it is: {@code x -> 5{3}} stores
     * {@code 5{3}} at x (Marko, 2026-11-11: "just store {3}5{3} at the space location"), and
     * {@code x?typeq -> {2}int::T} declares the span, where laid it was {@code ref(int::T,int::T)}, writing
     * {@code int::T}.
     */
    private static List<Obj> laidArgs(final Object tid, final List<Obj> args) {
        final List<Obj> laid = tid instanceof fURI furi &&
                (START_INST_TID.name().equals(furi.name()) || BRANCH_INST_TID.name().equals(furi.name()) ||
                        REF_INST_TID.name().equals(furi.name())) ? args : Lst.Helper.laid(args);
        // A READ'S COPIES ARE ITS ADDRESS'S POINT: from, at and pure_from lay their uri folded (Space.Helper.folded)
        return tid instanceof fURI furi && 1 == laid.size() && (FROM_INST_TID.name().equals(furi.name())
                || AT_INST_TID.name().equals(furi.name()) || PURE_FROM_INST_TID.name().equals(furi.name()))
                ? List.of(Space.Helper.folded(laid.getFirst()))
                : laid;
    }

    /**
     * A ZERO SPAN WITH NO AXIS IS id() (Marko, 2026-11-16): {@code {0}f} is f to the zero, the identity, and its point
     * stays (Marko, 2026-11-17): {@code {0}f{c}} is {@code c·f⁰}, {@code id{c}()}. An instruction's span is its own,
     * laid along code (Marko, 2026-12-03), so the same holds on a lst's axis: {@code [{0}plus(1)]} is {@code [id()]}.
     */
    private static Obj zeroSpanIsId(final Obj obj) {
        return obj instanceof Inst inst && inst.tid().s().isZero() ? instB(ID_INST_TID.p(inst.tid().p()), lst()) : obj;
    }

    private static List<Obj> laidArgsOf(final Object tid, final Obj... args) {
        return mParser.laidArgs(tid, new ArrayList<>(Arrays.asList(args)));
    }

    public static Parser m_inst_c() {
        return seq(choice(m_inst_furi(), m_type_prefix(Tokens.M_ISA_INST_TID)), // 0 inst_tid
                   seq(of('(').trim(),
                       choice(rec_internal(obj_rel_back_parser, m_call_prefix(MAP_INST_TID)), lst_internal(),
                              of("")).trim(), labeledCloser(of(')').trim(), "')' to close the inst args")).pick(
                           1), // 1 inst_args
                   seq(of('{').trim(), choice(of('?').map(t -> null), of("<j>").map(t -> null),
                                              new StatementsParser(m_call_prefix(MAP_INST_TID))), of('}').trim()).pick(1),
                   FuriRules.VID_POSTFIX) //  inst_code
                // inst_seed []
                .map(t -> Inst.Helper.fullSignature((Inst) new MInst(Triplet.with(pick(t, 1).equals("") ? lst() :
                                                                                          pick(t, 1) instanceof List ? lst(mParser.laidArgs(pick(t, 0), pick(t, 1))) :
                                                                                                  rec(mParser.<Map<Obj, Obj>>pick(t, 1)), Inst.f.of(mParser.<Obj>pick(t, 2)),
                                                                                  noobj()), // todo: encode seed in parser
                                                                     pick(t, 0), pick(t, 3))));
    }

    /**
     * The comment regions of {@code input}: a {@code [--} comment to its {@code --]} or the end of its line, whichever
     * comes first, and a {@code [==} comment to its first {@code ==]}.
     * <p>
     * A COMMENT IS OPAQUE, and so is a string. One left-to-right pass knows both: a comment marker counts only outside a
     * string literal, and a quote counts only outside a comment. Finding the strings first and the comments second once
     * let the apostrophe in {@code [== the web tool's *<url> ==]} open a string that ran to the next quote in the file —
     * hiding every comment marker in between, so the comment closed at a far later {@code ==]} and the statements in
     * between were deleted as comment text, with no error.
     * <p>
     * Quote spans follow these rules: an odd run opens a span ({@code '...'}, {@code "..."},
     * {@code """..."""}), an even run is empty-string literals ({@code ""}) and opens nothing, and a span closes on a
     * run of its own quote at least as long as the one that opened it. A backslash escapes the character after it.
     * These part from the grammar's in two places, which {@link #strEnd} and {@link #uriEnd} read as the grammar does:
     * an even run of four or more opens a str there ({@code """"a"""} is the str {@code "a}), and a quote inside a
     * bracketed uri is the uri's ({@code <it's>}).
     */
    private static List<int[]> commentRegions(final String input) {
        final List<int[]> regions = new ArrayList<>();
        final int length = input.length();
        int quoteCount = 0; // the run that opened the current string literal; 0 outside one
        char quoteChar = 0;
        boolean escaped = false;
        int i = 0;
        while (i < length) {
            final char c = input.charAt(i);
            if (0 == quoteCount && '[' == c) {
                final int end = commentEnd(input, i);
                if (-1 != end) {
                    regions.add(new int[]{i, end});
                    escaped = false;
                    i = end;
                    continue;
                }
            }
            if (escaped) {
                escaped = false;
                i++;
                continue;
            }
            if ('\\' == c) {
                escaped = true;
                i++;
                continue;
            }
            if ('\'' == c || '"' == c) {
                int run = 0;
                while (i + run < length && input.charAt(i + run) == c) run++;
                if (0 == quoteCount) {
                    if (0 != run % 2) {
                        quoteCount = run;
                        quoteChar = c;
                    }
                } else if (quoteChar == c && run >= quoteCount) {
                    quoteCount = 0;
                    quoteChar = 0;
                }
                i += run;
                continue;
            }
            i++;
        }
        return regions;
    }

    /**
     * Where the comment opening at {@code start} ends (exclusive), or -1 when no comment opens there: a {@code [--}
     * comment ends after its {@code --]} or at the end of its line, and a {@code [==} comment after its first
     * {@code ==]} — one with none is no comment.
     */
    private static int commentEnd(final String input, final int start) {
        if (input.startsWith("[--", start)) {
            final int close = input.indexOf("--]", start + 3);
            final int newline = input.indexOf('\n', start + 3);
            final int lineEnd = -1 == newline ? input.length() : newline;
            return -1 != close && close < lineEnd ? close + 3 : lineEnd;
        }
        if (input.startsWith("[==", start)) {
            final int marker = sourceHeaderMarker(input, start);
            if (marker >= 0) {
                final int end = sourceHeaderCommentEnd(input, marker + 1);
                if (end >= 0) return end;
            }
            final int close = input.indexOf("==]", start + 3);
            return -1 == close ? -1 : close + 3;
        }
        return -1;
    }

    private static int sourceHeaderMarker(final String input, final int start) {
        if (!input.startsWith("[==", start)) return -1;
        int marker = start + 3;
        while (marker < input.length() && Character.isWhitespace(input.charAt(marker))) marker++;
        return input.startsWith("|", marker) ? marker : -1;
    }

    /**
     * Find a structured comment's closing marker without interpreting its contents.
     */
    private static int sourceHeaderCommentEnd(final String input, final int start) {
        for (int i = start; i < input.length(); i++) {
            final char c = input.charAt(i);
            if (c == '\'' || c == '"') {
                // a str that never closes runs to the end, so the header has no closing marker
                i = strEnd(input, i) - 1;
            } else if (input.startsWith("==]", i)) {
                return -1;
            } else if (c == '|') {
                int end = i + 1;
                while (end < input.length() && Character.isWhitespace(input.charAt(end))) end++;
                if (input.startsWith("==]", end)) return end + 3;
            }
        }
        return -1;
    }

    /**
     * WHERE THE SOURCE HEADER LEADING {@code text} ENDS (exclusive), only whitespace before it, or -1 when none does:
     * found as the comment pre-pass finds it, its contents unread, so a header from a peer is skipped without building
     * anything it holds. An answer that printed leads with one ({@code [== | [std:out=>'3'] | ==] 1}).
     */
    public static int sourceHeaderEnd(final String text) {
        int start = 0;
        while (start < text.length() && Character.isWhitespace(text.charAt(start))) start++;
        final int marker = sourceHeaderMarker(text, start);
        return marker < 0 ? -1 : sourceHeaderCommentEnd(text, marker + 1);
    }

    /**
     * A leading source header and the body with its original line positions.
     */
    public record SourceHeader(Rec metadata, String body, boolean present) {
    }

    private static final Parser SOURCE_HEADER = new Parser() {
        private final Parser block = seq(of("[==").trim(), of('|').trim(), m_rec(), of('|').trim(), of("==]")).pick(2);

        @Override
        public Result parseOn(final Context context) {
            final String source = context.getBuffer();
            int position = context.getPosition();
            int start = -1;
            int end = -1;
            Rec metadata = MRec.rec0();
            while (position < source.length()) {
                if (Character.isWhitespace(source.charAt(position))) {
                    position++;
                    continue;
                }
                if (sourceHeaderMarker(source, position) >= 0) {
                    if (start >= 0) return context.failure("a source has one header", position);
                    final Result parsed;
                    try {
                        parsed = this.block.parseOn(new Context(source, position));
                    } catch (final ParseError e) {
                        // a refusal no rule reads past (a malformed coefficient on a type), as step() reports one
                        return e.getFailure();
                    } catch (final MTronException e) {
                        // a refusal of the whole parse (TypeAloneRefusal), at the header's start, as step() reports one
                        return context.failure(e.getMessage(), position);
                    }
                    if (parsed.isFailure()) return parsed;
                    start = position;
                    end = parsed.getPosition();
                    metadata = parsed.get();
                    position = end;
                    continue;
                }
                final int comment = commentEnd(source, position);
                if (comment < 0) break;
                position = comment;
            }
            final StringBuilder body = new StringBuilder(source);
            for (int i = start; i >= 0 && i < end; i++) {
                final char c = source.charAt(i);
                if (c != '\r' && c != '\n') body.setCharAt(i, ' ');
            }
            return new Context(source, position).success(new SourceHeader(metadata, body.toString(), start >= 0));
        }

        @Override
        public Parser copy() {
            return this;
        }
    };

    /**
     * Expand a module's source alias during parsing, before declarations leave the loading frame.
     */
    public static <T> T withSourcePrefix(final String prefix, final fURI root, final Supplier<T> parse) {
        final UnaryOperator<fURI> previous = SOURCE_PREFIX.get();
        SOURCE_PREFIX.set(address -> {
            if (!address.isPrefixed() || !prefix.equals(address.scheme())) return address;
            final fURI resolved = Component.Prefix.Helper.substitute(root, address, address.pathString());
            return fURI.of(address.s(), resolved.scheme(), resolved.host(), resolved.port(), resolved.machine(),
                           resolved.path(), resolved.p(), resolved.poly(), resolved.qMap(), address.templates());
        });
        try {
            return parse.get();
        } finally {
            if (previous == null) SOURCE_PREFIX.remove();
            else SOURCE_PREFIX.set(previous);
        }
    }

    /**
     * Read an optional {@code [== | [key=>value] | ==]} header before the first expression.
     */
    public static Parser m_source_header() {
        return SOURCE_HEADER;
    }

    /**
     * THE STATEMENTS OF A SOURCE, READ AS TEXT: the source cut at each {@code ;} that ends a statement (the end() its
     * sugar is), with no obj built. A caller that applies each statement before it reads the next reads them here
     * ({@link Machine.Helper#evaluate(String, java.util.function.Consumer)}): running a statement can have effects the
     * next one's reading needs (a type it declares, a sugar it imports), so no statement is read into objs before the
     * ones ahead of it have run. A {@code ;} ends a statement only outside a comment, a str, a bracketed uri and any parentheses,
     * brackets or braces, so {@code <a;b>}, {@code 'a;b'} and a body's statements ({@code inst(){ a; b }}) stay in the
     * statement that holds them. Operators are read from the left, each the longest that starts where it stands
     * ({@link #operators()}), as the grammar reads a sugar before what follows it: the {@code <} of {@code -<},
     * {@code <<} or {@code >=<} opens no uri, and the {@code <} after {@code >>=} in {@code x>>=<a;b>} does. Any other
     * {@code <} opens a bracketed uri when a {@code >} closes it on its line. The value is a {@link Token} per
     * statement, from its first character outside a comment to its last. Its {@link Token#getLine()} reads the source
     * from its start, so a caller asks it for a line only where it reports one. A statement of nothing but comments
     * and whitespace is no statement.
     */
    public static Parser endParser() {
        return END_PARSER;
    }

    private static final Parser END_PARSER = new Parser() {
        @Override
        public Result parseOn(final Context context) {
            final String source = context.getBuffer();
            final List<Token> statements = new ArrayList<>();
            final List<String> operators = operators();
            int depth = 0;
            int first = -1;
            int last = -1;
            int i = context.getPosition();
            while (i < source.length()) {
                final char c = source.charAt(i);
                final int comment = '[' == c ? commentEnd(source, i) : -1;
                if (-1 != comment) {
                    i = comment;
                    continue;
                }
                if (';' == c && 0 == depth) {
                    if (-1 != first) statements.add(new Token(source, first, last, source.substring(first, last)));
                    first = -1;
                    i++;
                    continue;
                }
                if (Character.isWhitespace(c)) {
                    i++;
                    continue;
                }
                if (-1 == first) first = i;
                if ('\'' == c || '"' == c) i = strEnd(source, i);
                else {
                    final int operator = operatorEnd(source, i, operators);
                    if (-1 != operator) i = operator;
                    else if ('<' == c) i = uriEnd(source, i);
                    else {
                        if ("([{".indexOf(c) >= 0) depth++;
                        else if (")]}".indexOf(c) >= 0 && depth > 0) depth--;
                        i++;
                    }
                }
                last = i;
            }
            if (-1 != first) statements.add(new Token(source, first, last, source.substring(first, last)));
            return context.success(statements, source.length());
        }

        @Override
        public Parser copy() {
            return this;
        }
    };

    /**
     * Where the str opening at {@code start} ends (exclusive), as {@link #m_str()} reads it: a {@code """} str at the
     * first {@code """} after its own, raw, and a {@code '} or {@code "} str at its closing quote, a backslash taking
     * the character after it. A str that never closes runs to the end of the source.
     */
    private static int strEnd(final String source, final int start) {
        if (source.startsWith("\"\"\"", start)) {
            final int close = source.indexOf("\"\"\"", start + 3);
            return -1 == close ? source.length() : close + 3;
        }
        final char quote = source.charAt(start);
        for (int i = start + 1; i < source.length(); i++) {
            if ('\\' == source.charAt(i)) i++;
            else if (quote == source.charAt(i)) return i + 1;
        }
        return source.length();
    }

    /**
     * The operators {@link #endParser()} reads, longest first: the start token of each sugar the grammar reads
     * ({@link #addSugar}) and of each sugar an instruction set of this machine declares ({@link #step}), and the
     * arrows of a pair ({@code =>}) and of a signature ({@code <=}). The {@code ;} is none: it ends a statement.
     */
    private static List<String> operators() {
        final Set<String> operators = new HashSet<>(List.of("=>", "<="));
        synchronized (mParser.class) {
            PARSERS.keySet().forEach(key -> operators.add(key.start().trim()));
        }
        if (Machine.loaded()) operators.addAll(declaredInfix(Machine.current().instset()).tokens());
        operators.remove(";");
        operators.remove("");
        return operators.stream().sorted(Comparator.comparingInt(String::length).reversed()).toList();
    }

    /**
     * Where the longest of {@code operators} that starts at {@code start} ends (exclusive), or -1 when none starts there.
     */
    private static int operatorEnd(final String source, final int start, final List<String> operators) {
        for (final String operator : operators)
            if (source.startsWith(operator, start)) return start + operator.length();
        return -1;
    }

    /**
     * Where the bracketed uri the {@code <} at {@code start} opens ends (exclusive): after the {@code >} that closes
     * it, the braces and brackets inside it holding a branch, a coefficient or a poly. A {@code <} that no {@code >}
     * closes on its line ({@link #BRACKETED_URI_CHAR} reads no control character and no {@code <}) ends after itself.
     */
    private static int uriEnd(final String source, final int start) {
        int depth = 0;
        for (int i = start + 1; i < source.length(); i++) {
            final char c = source.charAt(i);
            if (Character.isISOControl(c) || '<' == c) return start + 1;
            if ('{' == c || '[' == c) depth++;
            else if (('}' == c || ']' == c) && depth > 0) depth--;
            else if ('>' == c && 0 == depth) return i + 1;
        }
        return start + 1;
    }

    /**
     * {@code input} with its comment regions deleted. Every index after the first comment
     * shifts, so this is a buffer for <em>parsing</em>, never for locating anything in the
     * source — use {@link #prepare(String)} when a position has to be reported.
     */
    public static String stripComments(final String input) {
        final List<int[]> regions = commentRegions(input);
        if (regions.isEmpty()) return input;
        final StringBuilder result = new StringBuilder(input);
        for (int r = regions.size() - 1; r >= 0; r--) result.delete(regions.get(r)[0], regions.get(r)[1]);
        return result.toString();
    }

    /**
     * The source as the parser consumes it, plus the map back to the text it came from.
     * The grammar reads a buffer with comments deleted and the ends trimmed, which shifts
     * every index past the first comment; a diagnostic reported in those coordinates points
     * at the wrong place in the file, and no caller can recover the difference afterwards.
     * So the preparation keeps the association: {@link #toOriginal(int)} turns any index the
     * grammar produced back into a source offset.
     *
     * @param original  the source exactly as the caller handed it over
     * @param text      what the grammar parses — comments deleted, ends trimmed
     * @param offsets   {@code offsets[i]} is the original index of {@code text[i]}
     * @param endOffset the original index just past the last prepared character
     */
    private record Prepared(String original, String text, int[] offsets, int endOffset) {

        /**
         * A prepared source whose text is already the coordinate space — for a buffer a
         * combinator produced itself, where there is nothing to map back to.
         */
        static Prepared identity(final String buffer) {
            final int[] offsets = new int[buffer.length()];
            for (int i = 0; i < offsets.length; i++) offsets[i] = i;
            return new Prepared(buffer, buffer, offsets, buffer.length());
        }

        /**
         * The source offset of {@code index} in {@link #text}. An index at or past the end
         * of the prepared text is clamped to {@link #endOffset}, so a failure at end of input
         * is received where the last character of the expression sat.
         */
        int toOriginal(final int index) {
            return index < this.offsets.length ? this.offsets[index] : this.endOffset;
        }
    }

    /**
     * Prepare {@code code} for parsing — the same text {@code trim()} and
     * {@link #stripComments(String)} produced before, now carrying the index map.
     */
    private static Prepared prepare(final String code) {
        PARSE_GENERATION.incrementAndGet(); // a new source → a new memo epoch
        final List<int[]> regions = commentRegions(code);
        int start = 0;
        int end = code.length();
        while (start < end && Character.isWhitespace(code.charAt(start))) start++;
        while (end > start && Character.isWhitespace(code.charAt(end - 1))) end--;
        final StringBuilder text = new StringBuilder(end - start);
        final int[] offsets = new int[end - start];
        int kept = 0;
        int region = 0;
        for (int i = start; i < end; i++) {
            while (region < regions.size() && regions.get(region)[1] <= i) region++;
            if (region < regions.size() && regions.get(region)[0] <= i) continue; // inside a comment — skip it
            text.append(code.charAt(i));
            offsets[kept++] = i;
        }
        final int[] keptOffsets = kept == offsets.length ? offsets : Arrays.copyOf(offsets, kept);
        // THE TRIM COMES AFTER THE COMMENTS. `x   [-- note --]` ends in ']', so the raw trim above
        // does nothing; once the comment is deleted, the spaces before it are still in the text and
        // reach the grammar. Trim the prepared text again, and report end-of-input at the last KEPT
        // character — the raw end is inside the comment that was deleted.
        int from = 0;
        int to = kept;
        while (from < to && Character.isWhitespace(text.charAt(from))) from++;
        while (to > from && Character.isWhitespace(text.charAt(to - 1))) to--;
        final int endOffset = 0 == to ? end : keptOffsets[to - 1] + 1;
        return new Prepared(code, text.substring(from, to), Arrays.copyOfRange(keptOffsets, from, to), endOffset);
    }

    public static Parser m_paren_wrap(final Parser parser) {
        return m_paren_wrap(parser, false);
    }

    public static Parser m_paren_wrap(final Parser parser, boolean forced) {
        // A GROUP FOLLOWED BY A BODY IS AN INSTRUCTION (Marko, 2026-12-03): (a=>int::T){ +*a } is inst(a=>int::T){ +*a
        // }, so leave a following brace to the more specific instruction or relation literal parser.
        final Parser group = new RelationSpanParser(seq(of('(').trim(), parser, of(')').trim()).pick(1));
        return forced ? group : choice(seq(group, of("=>").not(), seq(m_furi_coefficient().not(), of('{')).not()).pick(0), parser);
    }

    /**
     * Only a relation value owns a coefficient after the group, and a vid after that, (a=>b){2}@x, as a typed
     * relation does (typedRel). Other groups leave both for their caller.
     */
    private static final class RelationSpanParser extends Parser {
        private final Parser group;
        private final Parser span = m_furi_coefficient();

        private RelationSpanParser(final Parser group) {
            this.group = group;
        }

        @Override
        public Result parseOn(final Context ctx) {
            final Result result = this.group.parseOn(ctx);
            if (result.isFailure() || !(result.get() instanceof Rel arrow)) return result;
            final Result suffix = this.span.parseOn(result);
            final Rel spanned = suffix.isFailure() ? arrow : arrow.tid(arrow.tid().s(coefficientOrOne(suffix.get()))).asRel();
            final Result at = suffix.isFailure() ? result : suffix;
            final Result vid = FuriRules.VID_POSTFIX.parseOn(at);
            if (vid.isFailure() || null == vid.get()) return at.success(spanned);
            final fURI address = vid.get();
            final Token token = new Token(ctx.getBuffer(), ctx.getPosition(), vid.getPosition(), null);
            return vid.success(rel(spanned.jvm(), proto(spanned.tid(), address, token), address));
        }

        @Override
        public Parser copy() {
            return new RelationSpanParser(this.group.copy());
        }
    }

    public static Parser m_call_prefix(final fURI headTID) {
        return m_call_prefix(m_paren_wrap(obj_no_code_parser), headTID);
    }

    /**
     * An obj, optionally followed by a chain. A zero span on an instruction is the identity wherever it is written, an
     * entry of a lst or an argument list as in a chain: an instruction's span is its own, laid along code, never along
     * the axis that holds it (Marko, 2026-12-03), so {@code [{0}plus(1)]} is {@code [id()]}.
     */
    public static Parser m_call_prefix(final Parser objParser, final fURI headTID) {
        // A DOT BEFORE A BRACE IS THE CHAIN'S: 1.{a,b} is a branch. A DOT BEFORE A VALUE IS '..'s (map), so the
        // first dot of '..value' is left for the chain element that reads it; '..{' keeps the branch path below
        return seq(opt(with_infix_tail(declared_infix_expression(objParser), opt(queried_infix_tail, null)), null),
                   opt(seq(of(".").trim(), seq(of('.').trim(), of('{').trim().not()).not(), of('{').trim().not()), '.'),
                   opt(labeled(m_code(), "an instruction name after '.' (e.g. plus, map, from)"), null),
                   FuriRules.VID_POSTFIX).map(t -> {
            if (((List) t).get(0) instanceof List) {
                return noobj();
            }
            final Obj first = mParser.pick(t, 0);
            final Obj second = mParser.pick(t, 2);
            if (null == first) return second;
            // A SPAN STAYS ON ITS INSTRUCTION (Marko, 2026-11-15), at the head of an expression as in a chain
            // (m_code): {2}*a is one from(a), a run of two that applying it traversals (Inst.Helper.runs). A ZERO
            // SPAN IS id() (Marko, 2026-11-16): {0}*a is f to the zero, the identity, never the noobj that
            // annihilated the chain after it. ITS POINT STAYS (Marko, 2026-11-17): {0}f{c} is c·f⁰, id{c}(). On
            // a lst's axis too (Marko, 2026-12-03): the span of an instruction is laid along code, so
            // [{0}plus(1)] is [id()]
            final Obj lead = zeroSpanIsId(first);
            if (null == second) return lead;
            final List<Inst> newCode = new ArrayList<>();
            if (lead.isNoObj() || !lead.isInst()) newCode.add(instB(headTID, lst(lead.isInst() ? noobj() : lead)));
            else newCode.add(lead.asInst());
            newCode.addAll(mParser.<Call>pick(t, 2).insts());
            return MCode.of(startAfterEnd(newCode), Tokens.CODE_TID, pick(t, 3)).tryToInst();
        });
    }

    public static Parser lst_internal() {
        return choice(of(','),
                      m_call_prefix(m_paren_wrap(obj_no_code_parser), MAP_INST_TID).separatedBy(of(',').trim())).map(
                t -> t.equals(',') ? mutableList() :
                        mutableList(((List) t).stream().filter(o -> o instanceof Obj).toList()));
    }

    public static Parser rec_internal(final Parser keyParser, final Parser valueParser) {
        return choice(of("=>").trim(),
                /*choice(seq(of('(').trim(), m_obj(), of("=>").trim(), m_obj(), of(')').trim()),*/
                      seq(keyParser, of("=>").trim(), valueParser).separatedBy(of(',').trim())).map(
                t -> t.equals("=>") ? mutableMap() : collectRec((List) t));
    }

    /**
     * Turns the separatedBy pair list into a rec.  A pair with a null key or value
     * is a malformed entry (a partial parse left a hole behind) — previously this
     * fell through to Collectors.toMap and died with a bare NullPointerException
     * (null message) deep inside HashMap.merge; now it reports as a diagnostic
     * naming the offending entry instead.
     */
    private static Map<Obj, Obj> collectRec(final List<?> pairs) {
        final Map<Obj, Obj> m = new LinkedHashMap<>();
        for (final Object o : pairs) {
            if (!(o instanceof List kv)) continue;
            final Obj key = pick(kv, 0);
            final Obj value = pick(kv, 2);
            if (null != key && null != value) {
                m.merge(key, value, Obj::append);
                // throw MTronException.of("rec entry malformed (missing key or value): %s", kv);
            }
        }
        return m;
    }

    /**
     * Formats a PetitParser failure against the source it came from: the snippet, the caret,
     * and the line:column are all in {@code prepared.original()} coordinates, while the
     * explanation is still derived from the prepared text the grammar actually read — the
     * position heuristics below only know about the characters the parser saw, and feeding them
     * the comment-bearing original would make them reason about text the grammar never read.
     */
    private static String formatParseError(final Result failure, final Prepared prepared) {
        final String buffer = prepared.original();
        final int pos = prepared.toOriginal(failure.getPosition());
        final int[] lc = Token.lineAndColumnOf(buffer, pos);
        final String rawMsg = failure.getMessage() != null ? failure.getMessage() : "unknown parse failure";

        // ── Build snippet context (~80 chars centered on failure) ──────
        final int contextRadius = 40;
        final int snippetStart = Math.max(0, pos - contextRadius);
        final int snippetEnd = Math.min(buffer.length(), pos + contextRadius);
        final String prefix = snippetStart > 0 ? "..." : "";
        final String suffix = snippetEnd < buffer.length() ? "..." : "";
        final String snippet =
                prefix + buffer.substring(snippetStart, snippetEnd).replace("\n", "\\n").replace("\r", "\\r") + suffix;

        // Caret position within the displayed snippet (adjust for "..." prefix)
        final int caretOffset = pos - snippetStart + (snippetStart > 0 ? 3 : 0);
        final String caretLine = " ".repeat(caretOffset) + "^";

        // ── Simplify the PetitParser message ───────────────────────────
        final String simplified = simplifyParseMessage(rawMsg, failure.getBuffer(), failure.getPosition(), snippet);

        return String.format("error at line %d, col %d:\n  %s\n  %s\n  %s", lc[0], lc[1], snippet, caretLine,
                             simplified);
    }

    /**
     * Failure labels written at expectation points ({@link #labeled}).
     * These are already the designed text — simplifyParseMessage passes them
     * through verbatim; the position heuristics that follow would otherwise
     * rewrite them into generic bracket talk.
     */
    private static String simplifyParseMessage(final String rawMsg, final String buffer, final int pos,
                                               final String snippet) {
        // a rule that declared what it expected has already said the best thing it can say
        if (null != rawMsg && LABELS.contains(rawMsg)) return rawMsg;
        if (pos >= buffer.length()) return "unexpected end of source — the expression is incomplete";
        return "unexpected '%s'".formatted(buffer.charAt(pos));
    }
    /**
     * /**
     * The one access point: mtron source in, an {@link Obj} out.
     * <p>
     * A source is one expression or a {@code ;}-separated sequence of them: one statement parses to that statement's obj, several parse to
     * a {@code code::T} whose statements are separated by {@code end()}. Nothing else splits a
     * source — a file, a command argument, a REPL line and a boot script all arrive here.
     * <p>
     * Failure is a value, not an exception: {@link Obj#isFail()} is true on the result, and its
     * message is a position-oriented explanation — source line and column, the offending
     * text, a caret, and what was expected. {@link #faultOf(Obj)} returns that same information
     * as data. It is a {@code fail::T} rather than a throw because the rest of the VM already
     * carries failure that way (a fail propagates through application and is caught at a
     * boundary); the parser was the one component that rendered its failure into a sentence at
     * the point of failure, where nothing downstream could use it.
     *
     * @param mtron source text — an expression, or a source of them
     * @return the parsed obj, or a {@code fail::T} describing where and why it stopped
     */
    /**
     * A brace directly on a type name, followed by {@code ::T}: a coefficient, never a branch.
     * Only the last character before the brace matters. Matching a whole name would scan every suffix
     * of a long bytes literal on the wire when no brace follows it.
     */
    private static final Pattern TYPE_COEFFICIENT = Pattern.compile("[A-Za-z0-9_.-]\\{([^{}]*)\\}\\s*::\\s*T");

    /**
     * One step of the traversal: the statement, where the next one starts, or the fault.
     */
    private record Step(Obj statement, int next, Obj fault) {
    }

    /**
     * Parse ONE statement from {@code position}, given the statement before it. The adjacency rule
     * lives here: two expressions may only follow one another when the first one ended a statement
     * (the ';' sugar records that as an {@code end()} instruction).
     */
    private static Step step(final Prepared prepared, final int position, final Obj previous) {
        final String text = prepared.text();
        final Result result;
        final Parser enclosingInfix = declaredInfix.get();
        try {
            final Parser infix = Machine.loaded() ? declaredInfix(Machine.current().instset()).parser() : null;
            if (infix == null) declaredInfix.remove();
            else declaredInfix.set(infix);
            result = cachedExpressionParser.parseOn(new Context(text, position));
        } catch (final StackOverflowError e) {
            return new Step(null, position,
                            parseFail(prepared, position, "infinite recursion in the parser — possible left recursion"));
        } catch (final ParseError e) {
            // a refusal no other rule may read past (a malformed coefficient on a type), reported where it was refused
            // in its own words, cInt's or the grammar's, which the parse message simplifier would replace
            final Failure refused = e.getFailure();
            return new Step(null, position, parseFail(prepared, prepared.toOriginal(refused.getPosition()), refused.getMessage()));
        } catch (final MTronException e) {
            // a construction-time type violation (nat::-3): the grammar read the value and the
            // value's type rejected it. It is already a mtron failure; keep its text, name the
            // source it came from, and locate it.
            return new Step(null, position,
                            parseFail(prepared, position, "%s%n\twhile parsing: %s".formatted(e.getMessage(), text)));
        } finally {
            if (null == enclosingInfix) declaredInfix.remove();
            else declaredInfix.set(enclosingInfix);
        }
        if (result.isFailure()) return new Step(null, position, parseFail(prepared, result));
        if (result.getPosition() <= position) {
            // m_call_prefix is a sequence of OPTIONAL parts, so it can "succeed" without consuming
            // anything. Ask the value rule what it objected to and report that instead.
            final Result probe = m_obj(false).parseOn(new Context(text, position));
            return new Step(null, position, parseFail(prepared, probe.isFailure() ? probe : result));
        }
        if (null != previous && !endsStatement(previous)) return new Step(null, position,
                                                                          parseFail(prepared, new Context(text, position).failure(EXPECTED_OBJ, position)));
        return new Step(result.get(), result.getPosition(), null);
    }

    /**
     * THE PROGRAM {@code mtron} READS AS, ITS LITERALS NOT YET CONSTRUCTED (Marko, 2026-12-26): reading a program runs
     * none of it. A value literal with a type other than a base type, or a {@code @vid}, is read as written, its tid
     * marked {@code ?proto} ({@link #proto}), and the instruction that takes it constructs it, right before that
     * instruction applies ({@link Inst.Helper#construct(Inst)}). A type literal is constructed as it is read
     * ({@link #m_type()}).
     */
    public static Obj parse(final String mtron) {
        return parse(mtron, false);
    }

    /**
     * THE VALUE {@code mtron} READS AS: its literals constructed as they are read, each type's constructor run, each
     * predicate judging its literal and each literal written at its vid, as a value that arrives (a file, a body, a page)
     * always was. A literal its type refuses fails the read, as a fault of the grammar's does.
     */
    public static Obj parseValue(final String mtron) {
        return parse(mtron, true);
    }

    private static Obj parse(final String mtron, final boolean value) {
        final Prepared prepared = prepare(mtron);
        final String text = prepared.text();
        if (text.isEmpty()) return noobj();
        // the ::T says this is a type position, so the brace on the type name is a coefficient: a
        // body cInt does not recognize is a malformed coefficient, not a branch segment
        final Matcher coefficients = TYPE_COEFFICIENT.matcher(text);
        while (coefficients.find()) {
            try {
                // an empty body is not a coefficient either: there is no "the coefficient is nothing"
                if (coefficients.group(1).isBlank()) throw new IllegalArgumentException("empty coefficient body");
                cInt.of(coefficients.group(1));
            } catch (final MTronException e) {
                // cInt's own refusal of a point it reads (min > max), in its words
                return parseFail(prepared, prepared.toOriginal(coefficients.start(1)), e.getMessage());
            } catch (final Exception e) {
                return parseFail(prepared, prepared.toOriginal(coefficients.start(1)), COEFFICIENT_BODY);
            }
        }
        return ScopedValue.where(READ, new Read(prepared, value)).call(() -> statements(prepared));
    }

    /**
     * Every statement of a prepared source, assembled ({@link #assemble}), or the fault of the first that fails. A caller
     * that applies each statement before it reads the next, as it must when a statement has effects the next one needs
     * (a type it declares, a sugar it imports, a {@code @vid} its run writes), reads the statements as text with
     * {@link #endParser()} and parses each one by itself.
     */
    private static Obj statements(final Prepared prepared) {
        final String text = prepared.text();
        final List<Obj> statements = new ArrayList<>();
        Obj previous = null;
        int position = 0;
        while (position < text.length()) {
            final Step step = step(prepared, position, previous);
            if (null != step.fault()) return step.fault();
            statements.add(step.statement());
            previous = step.statement();
            position = step.next();
        }
        return assemble(statements);
    }

    /**
     * Whether a parsed statement consumed the {@code ;} that ends it — the ';' sugar appends an
     * {@code end()} instruction, so a statement is closed when its last instruction is one.
     */
    private static boolean endsStatement(final Obj statement) {
        if (null == statement) return false;
        if (statement.isCode()) {
            final List<Inst> insts = statement.asCode().jvm();
            return !insts.isEmpty() && END_INST_TID.equals(insts.get(insts.size() - 1).tid().basePath());
        }
        return statement.isInst() && END_INST_TID.equals(statement.asInst().tid().basePath());
    }

    /**
     * The parse result as a {@code fail::T} carrying a {@link ParseFault}. Transient on purpose:
     * a parse fault is a value the caller inspects, not a frame on the machine's fail stack, and
     * the parser has to work before a machine is loaded (a boot file, an IDE, a test harness).
     */
    private static Obj parseFail(final Prepared prepared, final Result failure) {
        final int position = prepared.toOriginal(failure.getPosition());
        final int[] lc = Token.lineAndColumnOf(prepared.original(), position);
        return parseFail(
                new ParseFault(formatParseError(failure, prepared), prepared.original(), lc[0], lc[1], position));
    }

    private static Obj parseFail(final Prepared prepared, final int position, final String message) {
        final int[] lc = Token.lineAndColumnOf(prepared.original(), position);
        return parseFail(new ParseFault("error at line %d, col %d: %s".formatted(lc[0], lc[1], message),
                                        prepared.original(), lc[0], lc[1], position));
    }

    /**
     * A PARSE FAULT IS MINTED UNFILED. {@code MFail.fail} writes the fail into the machine's fail space as it mints
     * it ({@code ~::proc/fail/_?incrq}), which is right for a failure being REPORTED and wrong for one being
     * INSPECTED: a read that merely asks "is this text mtron?" — a JSON string value, a docker label, an MQTT
     * discovery field — produced a parse fail per non-mtron string and so added a frame to the fail stack of a
     * machine that had never failed. The fault travels as an ordinary {@code fail::T} either way, addressable once
     * a caller reports it; the parser itself costs the ledger nothing.
     */
    private static Obj parseFail(final ParseFault fault) {
        return MFail.transientFail(fault);
    }

    /**
     * The structured fault behind a {@link #parse(String)} failure, or {@code null} when the obj
     * is not a parse fail. A reader of the access point's output, not another access point.
     */
    public static ParseFault faultOf(final Obj obj) {
        return null != obj && obj.isFail() && obj.asFail().jvm() instanceof ParseFault fault ? fault : null;
    }

    /**
     * Assemble parsed statements: one is itself (the structure a single expression always had),
     * several are a code with {@code end()} between them (the structure the deleted {@code parseMulti}
     * built by hand).
     */
    private static Obj assemble(final List<Obj> statements) {
        if (statements.isEmpty()) return noobj();
        // One expression is that expression. Several are the chain the grammar built, joined
        // as parsed: ';' is sugar for an end() INST — an Obj with a place in the chain — so
        // nothing is stripped, inserted, or normalized away here. A ';' that produced an
        // end() stays in the program for whoever applies it.
        if (statements.size() == 1) return statements.get(0);
        final List<Inst> insts = new ArrayList<>();
        for (final Obj statement : statements) appendToInstList(insts, statement);
        return MCode.of(startAfterEnd(insts), Tokens.CODE_TID, null).tryToInst();
    }

    /**
     * ';' IS end(), AND WHAT FOLLOWS IT STARTS OVER (Marko, 2026-11-13): "; has a rng of noobj{0}. It should not
     * propagate it to the next inst. the next inst should be a start() dom noobj{0} and thus, no shared data across
     * ;". An instruction after an end() that is not a start gets a start() in front of it, wherever the end() came
     * from (the ';' sugar or a written .end()): {@code y -> {3}5; *y} is {@code start(y).ref({3}5).end().start().from(y)}
     * and reads y afresh. Without it, from(y) took end()'s noobj{0} and the statement never ran. A statement led by a
     * value already starts with its own start(x), and an empty one (';;') has nothing to start: an end() follows.
     */
    private static List<Inst> startAfterEnd(final List<Inst> insts) {
        final List<Inst> started = new ArrayList<>(insts.size() + 1);
        for (int i = 0; i < insts.size(); i++) {
            started.add(insts.get(i));
            if (END_INST_TID.equals(insts.get(i).tid().basePath()) && i + 1 < insts.size() &&
                    !START_INST_TID.equals(insts.get(i + 1).tid().basePath()) &&
                    !END_INST_TID.equals(insts.get(i + 1).tid().basePath()))
                started.add(instB(START_INST_TID, lst(noobj())));
        }
        return started;
    }

    /**
     * Where a failed parse stopped, and the same explanation its message carries. Reachable from
     * the fail itself ({@code fail.jvm()}), so a caller that needs to place a marker in a
     * source does not have to read prose.
     */
    public static final class ParseFault extends MTronException {

        private final String source;
        private final int line;
        private final int column;
        private final int position;

        private ParseFault(final String message, final String source, final int line, final int column,
                           final int position) {
            super(message, null, true);
            this.source = source;
            this.line = line;
            this.column = column;
            this.position = position;
        }

        public String source() {
            return this.source;
        }

        public int line() {
            return this.line;
        }

        public int column() {
            return this.column;
        }

        public int position() {
            return this.position;
        }
    }

    /**
     * Splits a parsed Code into independently executable segments at
     * {@code end()} instruction boundaries. {@code end()} instructions are
     * discarded — they serve only as separators between statements.
     */
    public static List<Code> splitCodeAtEnd(final Code code) {
        final List<Code> segments = new ArrayList<>();
        final List<Inst> current = new ArrayList<>();
        for (final Inst inst : code.jvm()) {
            if (END_INST_TID.equals(inst.tid().basePath())) {
                if (!current.isEmpty()) {
                    segments.add(MCode.of(new ArrayList<>(current)));
                    current.clear();
                }
            } else {
                current.add(inst);
            }
        }
        if (!current.isEmpty()) {
            segments.add(MCode.of(new ArrayList<>(current)));
        }
        return segments;
    }

    /**
     * Appends the instructions from an Obj (Code, Inst, or plain value) to the given list.
     */
    private static void appendToInstList(final List<Inst> insts, final Obj obj) {
        // noobj is an Obj (the zero), not the absence of one: a statement that parsed to it
        // stays in the program as start(noobj) rather than vanishing from the chain
        if (null == obj) return;
        if (obj.isCode()) {
            insts.addAll(obj.asCode().codeValue());
        } else if (obj.isInst()) {
            insts.add(obj.as());
        } else {
            insts.add(instB(START_INST_TID, lst(obj)));
        }
    }

    public static Parser m_comment() {
        return choice(seq(of("[--").trim(), any().starGreedy(of("--]")), of("--]").trim()),
                      seq(of("[==").trim(), any().starGreedy(of("==]")), of("==]").trim())).trim().map(t -> noobj());
    }

    public static Parser m_furi() {
        return m_furi(FULL_FURI_CHARS, true, true, true);
    }

    public static Parser m_furi_no_query() {
        return m_furi(FULL_FURI_CHARS, false, true, false);
    }

    /**
     * An RFC 3986 IP-literal host, read together with the {@code //} it follows: {@code //[::1]}. Everywhere else a
     * {@code [} opens the poly annotation, so the literal is only taken right after {@code //}, where no poly can
     * stand, and only when it holds a colon and nothing but hex digits, colons and dots (plus an optional zone,
     * {@code %eth0}). The text passes through unchanged; {@code fURI}'s own pattern reads it as the host.
     */
    public static Parser m_furi_ip_literal() {
        final Parser hexOrDot = anyOf("0123456789abcdefABCDEF.");
        return seq(of("//"), of('['), hexOrDot.star(), of(':'), hexOrDot.or(of(':')).star(),
                   opt(seq(of('%'), word().or(anyOf(".~-%")).plus()), null), of(']')).flatten();
    }

    /**
     * One character of the set, but not the {@code -} of a write arrow ({@code a/b->c} writes to {@code a/b}).
     */
    private static Parser m_furi_character(final String furiCharacterSet) {
        return seq(of("->").not(), anyOf(furiCharacterSet));
    }

    private static Parser m_furi_internal(final Parser furiCharacter, final boolean polynomial,
                                          final boolean coefficient, final boolean query, final boolean allowLeadingBranch) {
        return m_furi_internal(furiCharacter, polynomial, coefficient, query, allowLeadingBranch, false);
    }

    private static Parser m_furi_internal(final Parser furiCharacter, final boolean polynomial,
                                          final boolean coefficient, final boolean query, final boolean allowLeadingBranch,
                                          final boolean value) {
        // a quoted uri reads every written form of a location, :: included (<::a::{b,c}>, </a/b::x>); bare, a :: is a
        // type's (nat::29), so a bare location is read from its anchor (m_furi_location)
        final Parser element =
                (allowLeadingBranch ? m_furi_machine_branch().or(m_furi_ip_literal()) : m_furi_ip_literal()).or(
                                m_furi_host_branch()).or(word()).or(m_furi_template()).or(m_furi_branch_literal())
                        .or(m_furi_coefficient_marked_atom())
                        .or(allowLeadingBranch ? furiCharacter : seq(of("::").not(), furiCharacter));
        // a quoted uri may lead with its span before a `/` (`<{2}/m/int{3}>`): the text goes to f(), which reads it
        // ...and so may a quoted location (<{2}::a>, <{2}~::c>)
        final Parser first = allowLeadingBranch ?
                seq(m_furi_coefficient(), choice(of('/'), of("::"), of("~::")).and()).or(
                        m_furi_leading_coefficient_marked_atom()).or(element) : element;
        final Parser next = value ? element.or(m_furi_coefficient()) : element;
        final Parser contentParser = seq(first, next.star()).flatten();
        final Parser leadingBraceGuard = allowLeadingBranch ? of("") : of('{').not();
        // a bare uri never leads with a -, which is a negative number's or the minus sugar's, while a quoted one may
        // (<-ism>, Marko, 2026-12-25), as no sugar reads inside the brackets
        final Parser leadingDashGuard = allowLeadingBranch ? of("") : of('-').not();
        // A POINT THE TEXT ITSELF WRITES STANDS when none follows it here: past the data a // is data, so the brace
        // after it is the uri's own point (</a//{2}> is /a// with {2}), though the host branch took its text
        return new FuriPolyRuleParser(seq(leadingDashGuard, leadingBraceGuard, contentParser,
                                          opt(polynomial ? m_furi_poly_type() : none(), null),
                                          opt(coefficient ? m_furi_coefficient() : none(), null),
                                          opt(query ? (allowLeadingBranch ? FuriRules.BRACKETED_QUERY : FuriRules.QUERY) : none(), null)).map(
                t -> {
                    final String point = pick(t, 4);
                    final fURI read = (value ? fURI.Singleton.valueOf(pick(t, 2)) : f(pick(t, 2))).poly(pick(t, 3)).qString(pick(t, 5));
                    final fURI address = null == point ? read : read.p(coefficientOrOne(point));
                    final UnaryOperator<fURI> prefix = SOURCE_PREFIX.get();
                    return prefix == null ? address : prefix.apply(address);
                }));
    }

    /** A value's path coefficients have the opposite written form to the coefficients of a type slot. */
    public static Parser m_value_furi() {
        return m_furi(FULL_FURI_CHARS, true, true, true, true);
    }

    public static Parser m_furi(final String furiCharacterSet, final boolean polynomial, final boolean coefficient,
                                final boolean query) {
        return m_furi(furiCharacterSet, polynomial, coefficient, query, false);
    }

    private static Parser m_furi(final String furiCharacterSet, final boolean polynomial, final boolean coefficient,
                                 final boolean query, final boolean value) {
        // {x}y BEFORE {0} (Marko, 2026-11-19): a coefficient leads the uri after it, a zero one too, so {0}3 is 3 with
        // a zero coefficient, as {2}2 is 2 with {2}. Only the zero has a form with no y, {0}, the noobj shorthand, so
        // it is tried last. Tried first, it took the {0} of a q value and left the rest unread: start?hop={0}3(…)
        // parsed as start(start?hop={0}).3(…), with an instruction named 3
        return choice(seq(of("<>").trim()).map(x -> empty()),
                      // the empty uri counting something: <{2}> is <> + <>
                      seq(of('<'), m_furi_coefficient(), of('>')).map(x -> empty().p(coefficientOrOne(pick(x, 1)))),
                      // THE EMPTY URI WITH A QUERY (Marko, 2026-12-03): <?hop=0> and <{2}?hop=0> are fURIs the serializer
                      // writes, so they read back; bare, a ? after a value is the isa sugar, so only the bracketed form. Only
                      // where a query is read: the query's own dom/rng reads a uri without one, and building it here would
                      // recurse
                      query ? seq(of('<'), opt(m_furi_coefficient(), null), FuriRules.BRACKETED_QUERY, of('>')).map(
                              x -> empty().p(coefficientOrOne(pick(x, 1))).qString(pick(x, 2))) : none(),
                      // a bracket never opens on =, as <= is the typing arrow (inst?<=uri(x=>uri::T)), which the brackets'
                      // characters would otherwise read on to its => as the uri =uri(x=
                      seq(of('<'), of('=').not(), m_furi_internal(BRACKETED_URI_CHAR, polynomial, coefficient, query, true, value),
                          labeledCloser(of('>'), "'>' to close the uri")).pick(2),
                      // A quoted URI can name only its poly positions, optionally with a point and query.
                      polynomial ? seq(of('<'), m_furi_poly_type(), opt(coefficient ? m_furi_coefficient() : none(), null),
                                       opt(query ? FuriRules.BRACKETED_QUERY : none(), null), of('>')).map(
                              x -> empty().poly(pick(x, 1)).p(coefficientOrOne(pick(x, 2))).qString(pick(x, 3))) : none(),
                      m_furi_bare(furiCharacterSet, polynomial, coefficient, query, value), of("{0}").trim().map(t -> NOOBJ));
    }

    /**
     * A bare uri may lead with a coefficient — {@code {4}e} is the uri {@code e} with coefficient {@code {4}}
     * ({@code uri{4}::e}), not a stream. Parse the coefficient first, then the flat uri, and attach the coefficient.
     * A leading {@code {…}} that is NOT a coefficient (a branch) is rejected — it is a stream (objs), not a uri — save in
     * a bracket entry, which names a slot ({@link #m_furi_poly_type()}).
     */
    private static Parser m_furi_bare(final String furiCharacterSet, final boolean polynomial,
                                      final boolean coefficient, final boolean query, final boolean value) {
        return m_furi_location(furiCharacterSet, polynomial, coefficient, query, value).or(seq(opt(m_furi_coefficient(), null),
                                                                                        m_furi_internal(m_furi_character(furiCharacterSet), polynomial, coefficient, query, false, value)).map(t -> {
            final String c = pick(t, 0);
            final fURI f = pick(t, 1);
            return null == c ? f : f.p(value ? f.p().mult(coefficientOrOne(c)) : coefficientOrOne(c));
        }));
    }

    /**
     * A BARE LOCATION (docs/design/furi-location-data.md §12): a bare uri that starts with a machine anchor, {@code ::}
     * (this host's root), {@code ~::} (here) or {@code //host::} (a peer, or the last of a route's, {@code //0//1::b}), is a
     * location, and it runs on through
     * {@code ::name}, {@code //host}, {@code /data} and {@code :var}: {@code move(::a::b)}, {@code *<//0::a/x>}. Nothing
     * else bare starts so, as a name before {@code ::} is a type ({@code nat::29}) and so is a leading coefficient
     * ({@code {0}::T}): a counted location is bracketed ({@code <{2}::a>}), and so is one written data first
     * ({@code </a/b::x>}).
     */
    private static Parser m_furi_location(final String furiCharacterSet, final boolean polynomial,
                                          final boolean coefficient, final boolean query, final boolean value) {
        final Parser host = seq(choice(m_furi_ip_literal(), m_furi_host_branch(),
                                       seq(of("//"), word().or(anyOf("~%$!#_-+*")).plus())), opt(seq(of(':'), digit().plus()), null));
        // a route's hosts lead its last one's machine part too (//0//1::b)
        final Parser anchor = choice(of("::").and(), seq(of('~'), of("::").and()), seq(host.plus(), of("::").and()));
        final Parser element = m_furi_machine_branch().or(m_furi_ip_literal()).or(m_furi_host_branch()).or(word())
                .or(m_furi_template()).or(m_furi_branch_literal()).or(m_furi_coefficient_marked_atom())
                .or(m_furi_character(furiCharacterSet));
        // a point the text itself writes stands when none follows it, as in m_furi_internal (//0::a/x//{2})
        return new FuriPolyRuleParser(seq(seq(anchor, (value ? element.or(m_furi_coefficient()) : element).star()).flatten(),
                                          opt(polynomial ? m_furi_poly_type() : none(), null),
                                          opt(coefficient ? m_furi_coefficient() : none(), null), opt(query ? FuriRules.QUERY : none(), null)).map(
                t -> {
                    final String point = pick(t, 2);
                    final fURI read = (value ? fURI.Singleton.valueOf(pick(t, 0)) : f(pick(t, 0))).poly(pick(t, 1)).qString(pick(t, 3));
                    return null == point ? read : read.p(coefficientOrOne(point));
                }));
    }

    public static Parser m_furi_poly_type() {
        // AN EMPTY BRACKET (Marko, 2026-12-15): person[,] names no slots, the poly "," fURI.polyParsed reads as empty.
        // A BRACKET ENTRY NAMES A SLOT (Marko, 2026-12-15), never a type or a value, so an entry that leads with a brace
        // that is no coefficient is a branch of slots, read as its quoted form is: rec[{left,right}{+}]::T is
        // rec[<{left,right}{+}>]::T, while a bare {a,b} outside a bracket stays a stream (m_furi_bare)
        return seq(of('[').trim(), of(',').trim(), of(']').trim()).map(t -> List.of(",")).or(seq(of('[').trim(),
                                                                                                 seq(opt(m_furi_coefficient(), cInt.ONE()), FuriRules.POLY_ELEMENT.or(FuriRules.POLY_SLOT),
                                                                                                     opt(seq(of("=>").trim(), FuriRules.POLY_ELEMENT), "")).flatten()
                                                                                                         .separatedBy(of(',').trim()), labeledCloser(of(']').trim(),
                                                                                                                                                     "']' to close the uri poly — a uri poly can not nest (an element is a type, not another poly)")).map(
                t -> ((List) (pick(t, 1))).stream().filter(c -> !c.equals(',')).map(Object::toString).toList()));
    }

    /**
     * Parses a branch segment — {@code {c,d}} or {@code {{2}c,d}} — the value-level stream ({@code +}, branching)
     * and the type-level union ({@code /m/{str,int}::T}). Mirrors {@link #m_furi_poly_type()}, which is the same
     * element list over {@code [ ]} (the poly, {@code ·}, extension); this one is {@code { }} and carries no
     * {@code =>} pair (branches are lst-like, not rec-like). The coefficient parser runs first, so {@code {2}c}
     * is a coefficient-marked atom and {@code c} is a plain atom.
     */
    public static Parser m_furi_branch() {
        return seq(of('{').trim(), labeled(seq(of('}').not(), seq(opt(m_furi_coefficient(), cInt.ONE()),
                                                                  FuriRules.POLY_ELEMENT).flatten()).map(t -> pick(t, 1)),
                                           "a coefficient body — {int,int}, {,int}, {int,}, {int}, or a sugar encoding such as {*}, {+}, {?}").separatedBy(
                of(',').trim()), of('}').trim()).map(
                t -> ((List) (pick(t, 1))).stream().filter(c -> !c.equals(',')).map(Object::toString).toList());
    }

    /**
     * Parses a branch segment as its raw string — {@code {c,d}} or {@code {{2}c,d}} — for the path content, so it is
     * re-read by {@code f(...)}/the regex. A {@code {cInt}} is NOT a branch: the negative lookahead defers it to
     * {@link #m_furi_coefficient()} (so {@code a/b/c{2}} keeps {@code {2}} as the coefficient, not a segment).
     * Handles one level of nesting (a coefficient inside a branch).
     */
    public static Parser m_furi_branch_literal() {
        return seq(m_furi_coefficient().not(), of('{'), labeled(m_furi_branch_body(),
                                                                "a coefficient body — {int,int}, {,int}, {int,}, {int}, or a sugar encoding such as {*}, {+}, {?}"),
                   of('}')).map(t -> "{" + pick(t, 2) + "}");
    }

    /**
     * A HOST BRANCH, read together with the {@code //} it follows: {@code //{ginger,chibi}}, {@code //{0,1}}. A host
     * holds no coefficient, so a brace there is always a sum of names, a numeric one too, where anywhere else the
     * coefficient takes a numeric brace first ({@link #m_furi_branch_literal}). Like the IP literal
     * ({@link #m_furi_ip_literal}), it is taken only right after {@code //}, and the text passes through unchanged for
     * {@code fURI} to read: {@code fURI.branches} flattens it.
     */
    public static Parser m_furi_host_branch() {
        return seq(of("//"), of('{'), m_furi_branch_body(), of('}')).flatten();
    }

    /**
     * A MACHINE BRANCH, read together with the {@code ::} it follows: {@code ::{b,c}}, {@code ::{0,1}}. A brace right
     * after {@code ::} is a sum of labels, never a coefficient (docs/design/furi-location-data.md), as one right after
     * {@code //} is a sum of hosts ({@link #m_furi_host_branch}); the text passes through for {@code fURI} to read, which
     * takes one whole number last, after a closing with nothing after it, as the location's point ({@code ::a::{2}}).
     */
    public static Parser m_furi_machine_branch() {
        return seq(of("::"), of('{'), m_furi_branch_body(), of('}')).flatten();
    }

    /**
     * A branch's body, the text between its braces, holding one level of nested braces (a point on an element).
     */
    private static Parser m_furi_branch_body() {
        return seq(of('{'), noneOf("}").star(), of('}')).flatten().or(noneOf("}")).plus().flatten();
    }

    /**
     * Parses a coefficient-marked atom — {@code /{2}c} — a path segment that carries a multiplicity on the atom. The
     * leading {@code /} is mandatory, so the marker is only read at a segment boundary: {@code a/b/c{2}} ends in the
     * coefficient {@code {2}} (it follows the atom {@code c}, not a slash), while {@code a/b/{2}c} is the segment
     * {@code {2}c}. The {@code {2}} is a point: every branch through the segment counts twice.
     */
    private static Parser m_furi_coefficient_marked_atom() {
        return seq(of("/"), m_furi_coefficient(), word().or(m_furi_template())).map(
                t -> "/" + "{" + pick(t, 1) + "}" + pick(t, 2));
    }

    /**
     * A leading coefficient-marked atom — {@code {0}a} — valid only at the very start of a {@code < >}-quoted uri
     * (there is no preceding slash to mark the segment boundary; the quote itself does). Mirrors
     * {@link #m_furi_coefficient_marked_atom()} without the mandatory slash.
     */
    private static Parser m_furi_leading_coefficient_marked_atom() {
        return seq(m_furi_coefficient(), word().or(m_furi_template())).map(t -> "{" + pick(t, 0) + "}" + pick(t, 1));
    }

    /**
     * {@link cInt#of(String)} is the authority on coefficient bodies and throws on a malformed one.
     * The parser may not throw, so a malformed coefficient degrades to the neutral coefficient here;
     * the checks that can name the problem (the type-position check, the label registry) are what
     * report it as a failure.
     */
    private static cInt coefficientOrOne(final Object raw) {
        try {
            return cInt.of(null == raw ? null : raw.toString());
        } catch (final Exception e) {
            return cInt.ONE();
        }
    }

    /**
     * A VALUE IS {point}value{span} (Marko, 2026-11-10): a trailing coefficient is the value's span, and it stays on the
     * value's tid, curled up, until a space gives it an axis (Marko, 2026-11-11): {3}5{3} is one int that counts 9, not the
     * lst of its copies, and 5{3}@xyz is 5 at xyz/0, xyz/1 and xyz/2. A ranged span is a range coefficient on the span
     * (Marko, 2026-12-28), curled the same way: {n}, {m,n}, {m,}, {?}, {+} and {*} are spans, so x -> 3{1,2} writes the
     * int 3 with the span {1,2}. A value takes no negative span as a final value (the span and point coefficient algebra
     * article), so a brace whose least value is negative ({-1}, {??}, {**}, {,3}) is no span and the value parser leaves
     * it unread: 3{-1} reads as 3 and stops at the brace. The body is a coefficient's (m_furi_coefficient), read as
     * cInt reads it and refused where it stands, as a type's coefficient is (coefficientAt): a range whose least value
     * exceeds its greatest ({5,3}) in cInt's words, and a bound past a long as the grammar's coefficient body.
     * A uri is the exception (Marko, 2026-11-24): its span is its power, realized when the uri is made (m_uri, MUri), so
     * it never stays curled, and a quoted uri reads a negative span as well, its converse ({@code <a/b/c>{-1}}), and a
     * span range, the sum of its powers ({@code <left>{3,5}}, Marko 2026-12-15; Uri.Helper.power). So is a rec, whose
     * span is its power under the traversal join ({@code [a=>b]{-1}}, {@code [a=>b,b=>c]{+}}; Rec.Helper.power).
     */
    private static Parser m_value_span() {
        return new ValueSpanParser();
    }

    private static final class ValueSpanParser extends Parser {

        private final Parser body = m_furi_coefficient();

        @Override
        public Result parseOn(final Context ctx) {
            final Result read = this.body.parseOn(ctx);
            if (read.isFailure()) return read;
            final cInt span = coefficientAt(ctx, read.get(), ctx.getPosition() + 1);
            return null == span.min() || span.min() < 0 ? ctx.failure("a value's span is not negative")
                    : read.success(span);
        }

        @Override
        public Parser copy() {
            return new ValueSpanParser();
        }
    }

    public static Parser m_furi_coefficient() {
        return seq(of('{'), labeled(choice(seq(opt(seq(opt(of('-'), ""), digit().plus()), ""), of(','),
                                               opt(seq(opt(of('-'), ""), digit().plus()), "")).flatten(),
                                           seq(opt(of('-'), ""), digit().plus()).flatten().map(t -> t + "," + t), of(","), of("**"), of("-*"),
                                           of("-?"), of('*'), of('+'), of('-'), of("??"), of('?')),
                                    COEFFICIENT_BODY),
                   of('}')).map(t -> pick(t, 1).toString());
    }

    /**
     * What a coefficient's body may be: the label of the grammar's coefficient (m_furi_coefficient) and of the refusals
     * of a body cInt reads (coefficientAt, TypeCoefficientParser and the type coefficient check in parse). A branch's
     * body keeps its own label (m_furi_branch, m_furi_branch_literal).
     */
    private static final String COEFFICIENT_BODY =
            "a coefficient body — {int,int}, {,int}, {int,}, {int}, or a sugar encoding such as {*}, {**}, {?}, {??}, {+}";

    /**
     * The coefficient a body the grammar read is, as cInt reads it, or a refusal no rule reads past, where the body
     * stands: in cInt's words when cInt refuses the body ({5,3}: its least value exceeds its greatest), and as the
     * grammar's coefficient body when cInt cannot read it at all (a bound past a long).
     */
    private static cInt coefficientAt(final Context ctx, final String body, final int position) {
        try {
            return cInt.of(body);
        } catch (final MTronException e) {
            throw new ParseError(ctx.failure(e.getMessage(), position));
        } catch (final RuntimeException e) {
            throw new ParseError(ctx.failure(COEFFICIENT_BODY, position));
        }
    }

    /**
     * Parser for template expressions ${...} within fURIs.
     * Matches ${expr} where expr can be any Metatron expression (including function calls).
     * Returns the full ${...} string to be preserved in the fURI.
     */
    public static Parser m_furi_template() {
        // Match ${ followed by any characters (including nested parens) until }
        // We need to handle balanced braces, but for simplicity we'll match non-} chars
        // For expressions with nested braces like ${[a=>b]}, we'd need more complex parsing
        return seq(of("${"), noneOf("}").star().flatten(), of("}")).map(t -> "${" + pick(t, 1) + "}");
    }

    private static Parser m_furi_query_key() {
        return word().or(anyOf("+#_-")).plus();
    }

    public static Parser m_furi_query() {
        return m_furi_query(m_furi_query_key(), false);
    }

    private static Parser m_furi_query(final Parser key, final boolean bracketed) {
        // Only the closing > disambiguates a query sum from the end of a statement.
        final Parser quoted = choice(seq(of('\''), noneOf("'\\").or(of("\\").seq(any())).star(), of('\'')),
                                     seq(of('"'), noneOf("\"\\").or(of("\\").seq(any())).star(), of('"')));
        final Parser list = seq(of("["), choice(quoted, word(), anyOf(QMAP_POLY_VALUE_CHARS)).star(), of("]"));
        final Parser term = choice(seq(opt(m_furi_coefficient(), null), choice(list, quoted)),
                                   m_furi_no_query(), word().or(anyOf(QMAP_VALUE_CHARS)).plus());
        final Parser value = labeled(bracketed ? term.separatedBy(of(';')) : term,
                                     "a value for the query parameter ('=' must be followed by one)");
        final Parser pair = seq(key, opt(seq(of("="), value), ""));
        return seq(of("?"), seq(opt(m_furi_inst_dom_rng(), ""), opt(of("&"), ""),
                                opt(choice(m_furi_template(), pair).separatedBy(of("&")), "").flatten())).map(
                t -> mParser.<List<String>>pick(t, 1).stream().reduce((a, b) -> a + b).orElse(""));
    }

    public static Parser m_furi_inst_dom_rng() {
        // A SIDE MAY BE A COEFFICIENT ALONE (Marko, 2026-12-03): its type is the unstated one, #, in that amount, so
        // ?<={*}(…) is a barrier and ?<={2,3}(…) takes two or three, and {0} stays the zero type, so ?{0}<=str(…) is a
        // terminal and ?int{*}<={0}(…) an initial. Alone, with no <=, a coefficient is the dom: ?{*}(…), ?{5}(…). It
        // must be followed by the args or the next query key, so a uri's ?{2}int::T stays the isa it was
        final Parser side = choice(FuriRules.SIGNATURE_SIDE,
                                   m_furi_coefficient().map(c -> coefficientOrOne(c).isZero() ? NOOBJ : ALL.p(coefficientOrOne(c))));
        return choice(seq(opt(side, null), of("<=").trim(), opt(side, null)),
                      seq(m_furi_coefficient(), anyOf("(&").and()).map(t -> {
                          final cInt c = coefficientOrOne(pick(t, 0));
                          return Arrays.asList(null, "<=", c.isZero() ? NOOBJ : ALL.p(c));
                      }),
                      new TypeAloneRefusal()).map(t -> {
            String domrng = "";
            final fURI dom = pick(t, 2);
            final fURI rng = pick(t, 0);
            // A STATED SIDE STAYS STATED, ITS DEFAULT INCLUDED: the default typing is #{*}<=#{?} (Marko, 2026-12-19), but
            // the fURI reads an unstated side as # (AbstractfURI.dom()/rng()), so a dropped #{?} dom took no lhs and
            // |inst?#{?}<=#{?}(…), the space modules' head, answered noobj
            if (null != dom) domrng = "dom=" + dom;
            if (null != rng) {
                if (null != dom) domrng = domrng + "&";
                domrng = domrng + "rng=" + rng;
            }
            return domrng;
        });
    }

    public static Parser m_inst_furi() {
        // AN INSTRUCTION IS {span}inst{point}, as a type is: a leading coefficient is a run of the instruction (Marko,
        // 2026-11-09: {2}plus{3}(34) is plus{3}(34).plus{3}(34)), so it is the tid's span, not the point m_furi_bare
        // would read it as. Every span stays on the tid, a run a code pattern matches and applying traversals (Marko,
        // 2026-11-15), and m_code drops a zero one: a zero run is no step
        return seq(opt(m_furi_coefficient(), null), FuriRules.SIGNATURE_SIDE,
                   opt(FuriRules.QUERY, ""), opt(of("::").trim(), "::")).map(t -> {
            final fURI tid = mParser.<fURI>pick(t, 1).qString(mParser.pick(t, 2));
            return null == pick(t, 0) ? tid : tid.s(coefficientOrOne(pick(t, 0)));
        });
    }

    public static Parser m_obj(final boolean allowParens) {
        return allowParens ? m_paren_wrap(obj_parser) : obj_parser;
    }

    public static Parser m_obj() {
        return mParser.m_obj(true);
    }

    public static Parser m_obj_no_sugar() {
        return obj_no_call_parser.or(inst_parser);
    }

    public static Parser m_noobj() {
        return seq(of("noobj"), opt(m_furi_coefficient(), null)).trim().map(t -> noobj());
    }

    public static Parser m_objs() {
        return choice(seq(of('{').trim(), of(',').trim(), of('}').trim()),
                      seq(of('{').trim(), m_call_prefix(MAP_INST_TID).separatedBy(of(',').trim()), of('}').trim()).pick(
                              1)).map(t -> objs(((List) t).stream().filter(x -> x instanceof Obj).toList()));
    }

    /**
     * THE POLY RULE, AS A PARSE FAILURE. {@code fURI.of} rejects a poly that reads a keyed map or nests a list, and
     * the mtron grammar probes alternatives by CONSTRUCTING candidate types first — {@code +[a=>+2]} is plus applied
     * to a rec, but the type rule also tries to read {@code +[a=>+2]} as a typed uri and would build it before seeing
     * that no {@code ::T} follows. A construction error there must fail THIS alternative (so the probe backtracks and
     * the value reading wins), not abort the whole parse. A uri that really is malformed still APIs the rule's
     * message, as a positioned parse failure, because no alternative consumes it.
     */
    private static final class FuriPolyRuleParser extends Parser {

        private final Parser inner;

        private FuriPolyRuleParser(final Parser inner) {
            this.inner = inner;
        }

        @Override
        public Result parseOn(final Context ctx) {
            try {
                return this.inner.parseOn(ctx);
            } catch (final MTronException e) {
                return ctx.failure(e.getMessage(), ctx.getPosition());
            }
        }

        @Override
        public Parser copy() {
            return new FuriPolyRuleParser(this.inner.copy());
        }

        @Override
        public List<Parser> getChildren() {
            return List.of(this.inner);
        }

        @Override
        public void replace(final Parser source, final Parser target) {
            // immutable: the inner parser is fixed at construction
        }
    }

    /**
     * A TYPE ALONE IS NO DOMAIN (Marko, 2026-12-19): in {@code abc?x{*}()} the {@code x} could be the domain's type or a
     * query key, so the written form is refused, and the domain is written {@code abc?<=x{*}()}. A coefficient alone is still
     * the domain ({@code abc?{*}()}), as no key is one, and a plain word is still the query key it is ({@code ?block}).
     * This rule reads nothing: it fails, so the query's keys read what follows, or it refuses the whole parse.
     */
    private static final class TypeAloneRefusal extends Parser {

        @Override
        public Result parseOn(final Context ctx) {
            final Result side = FuriRules.SIGNATURE_SIDE.parseOn(ctx);
            if (side.isFailure())
                return side;
            final fURI type = side.get();
            final String text = ctx.getBuffer();
            final int next = side.getPosition();
            if ((type.p().isOne() && type.s().isOne()) || next >= text.length() || ('(' != text.charAt(next) && '&' != text.charAt(next)))
                return ctx.failure("a domain written after <=", ctx.getPosition());
            throw MTronException.of("%s after ? could be the domain or a query key: write the domain ?<=%s", type, type);
        }

        @Override
        public Parser copy() {
            return new TypeAloneRefusal();
        }
    }

    /**
     * A type's brace is a COEFFICIENT, not a branch: {@code int{3}::T} is three ints, and
     * {@code int{a,b,c}::T} is a malformed coefficient rather than a type with a branch segment. The
     * {@code ::T} is what tells the parser it is in a type position, so the check runs over the
     * type text once its prefix is read, and {@link cInt}, the authority on coefficient bodies, checks
     * every coefficient the grammar reads there: a span, a point, a term's point in a branch and a
     * side of the query ({@code {5,2}int::T}, {@code /m/{{5,2}int,str}}, {@code int?{5,2}<=int}). The
     * trailing {@code {...}} on a name, before the query, is the type's point even where the grammar
     * reads a branch. A point cInt refuses ({@code {5,2}}, min &gt; max) is refused in cInt's words, and
     * a body cInt cannot read at all as the grammar's coefficient body, at the body, for a type
     * literal, a relation's type and a value's type alike ({@code int{5,2}::3}): the refusal is
     * thrown, so no other rule reads the text again with the point read as {@code {1}}. A brace
     * after a {@code //}, a {@code ::} or a {@code $} is read as a host's, a machine's or a
     * template's, whatever its body, and a point fURI reads there ({@code ::a::{2}},
     * {@code /a//{2}}) it checks itself; one after a single {@code /} or the {@code <} that quotes the
     * uri is a branch, save a coefficient the grammar reads there
     * ({@code /a/{2}}, {@code <{2}>}, {@code <{2}/m/int>}): {@code /m/{{2}int,str}} and
     * {@code <{{3}int,str}>} are sums at the point 1, their terms' points inside the branch, while
     * {@code /m/{{2}int,str}{4}} has the point {@code {4}}. A brace inside the type's bracket is an
     * entry's, a slot's coefficient or a branch of slots ({@code rec[{left,right,up}]::T}), never the
     * type's, so only a brace outside every bracket is read.
     */
    private static final class TypeCoefficientParser extends Parser {

        private final Parser inner;

        private TypeCoefficientParser(final Parser inner) {
            this.inner = inner;
        }

        @Override
        public Result parseOn(final Context ctx) {
            final Result result = this.inner.parseOn(ctx);
            if (result.isFailure()) return result;
            final String text = ctx.getBuffer().substring(ctx.getPosition(), result.getPosition());
            if (text.indexOf('{') < 0) return result;
            // EVERY COEFFICIENT THE GRAMMAR READS IS cInt's TO CHECK (Marko, 2026-12-27: "the coefficient cInt should say
            // min > max"): a span, a point, a term's point in a branch and a side of the query alike. A brace after a //,
            // a :: or a $ the grammar reads as a host's, a machine's or a template's, whatever its body
            // (m_furi_host_branch, m_furi_machine_branch, m_furi_template), so it is passed whole, and a point fURI reads
            // there it checks itself
            final Parser coefficient = m_furi_coefficient();
            for (int i = 0, depth = 0; i < text.length(); i++) {
                final char ch = text.charAt(i);
                if ('[' == ch) depth++;
                else if (']' == ch) depth--;
                else if ('{' == ch && 0 == depth) {
                    final char before = 0 < i ? text.charAt(i - 1) : 0;
                    if ('$' == before || (1 < i && ('/' == before || ':' == before) && before == text.charAt(i - 2))) {
                        for (int braces = 0; i < text.length(); i++) {
                            if ('{' == text.charAt(i)) braces++;
                            else if ('}' == text.charAt(i) && 0 == --braces) break;
                        }
                        continue;
                    }
                    final Result read = coefficient.parseOn(new Context(text, i));
                    if (read.isFailure()) continue;
                    // a point cInt refuses (min > max), refused in its words where it stands
                    coefficientAt(ctx, read.get(), ctx.getPosition() + i + 1);
                }
            }
            // THE TRAILING BRACE ON A NAME IS THE TYPE'S POINT, whatever the grammar reads there: int{a,b,c}::T is a
            // malformed point, not a branch. The type's own text ends where its query starts, at a ? outside every
            // bracket and brace, as fURI reads it
            int close = -1;
            for (int i = 0, depth = 0, braces = 0; i < text.length(); i++) {
                final char ch = text.charAt(i);
                if ('[' == ch) depth++;
                else if (']' == ch) depth--;
                else if (0 != depth) continue;
                else if ('{' == ch) braces++;
                else if ('}' == ch && 0 < braces && 0 == --braces) close = i;
                else if ('?' == ch && 0 == braces) break;
            }
            if (close < 0) return result;
            // its opening brace is matched by depth from the end: a branch's term may carry its own point
            // ({{2}int,str}), and the nearest brace before the branch's close is that point's
            int open = close;
            for (int depth = 0; 0 <= open; open--) {
                if ('}' == text.charAt(open)) depth++;
                else if ('{' == text.charAt(open) && 0 == --depth) break;
            }
            if (open < 0) return result;
            // after a single / or the < that quotes the uri a brace is a branch, and after a //, a :: or a $ a host's, a
            // machine's or a template's; a coefficient the grammar reads there was checked above
            final char before = 0 < open ? text.charAt(open - 1) : 0;
            if ("$/<".indexOf(before) >= 0 || (1 < open && ':' == before && ':' == text.charAt(open - 2)))
                return result; // a path branch, not a coefficient
            // A REFUSED POINT IS FINAL, on a type literal and on a value's type alike (Marko, 2026-12-27: "int{5,2}::3
            // should throw an exception"): thrown, no other rule reads the text again with the point read as {1}
            try {
                cInt.of(text.substring(open + 1, close));
            } catch (final Exception e) {
                // a body cInt cannot read at all is refused at its body as the grammar's coefficient body
                throw new ParseError(ctx.failure(COEFFICIENT_BODY, ctx.getPosition() + open + 1));
            }
            return result;
        }

        @Override
        public Parser copy() {
            return new TypeCoefficientParser(this.inner.copy());
        }

        @Override
        public List<Parser> getChildren() {
            return List.of(this.inner);
        }

        @Override
        public void replace(final Parser source, final Parser target) {
            // immutable: the inner parser is fixed at construction
        }
    }

    public static Parser m_type_prefix(final fURI baseType) {
        // a type is {span}type{point}: a leading coefficient is the span (how many in a row), not the point that
        // m_furi_bare would read it as; `{0}::T` is the noobj type, so a coefficient right before `::` is not a span
        return (null == baseType) ? seq(opt(seq(m_furi_coefficient(), of("::").not()).pick(0), null),
                                        FuriRules.TYPE, of("://").not(),
                                        of(":").repeat(2, Integer.MAX_VALUE)).map(
                t -> null == pick(t, 0) ? pick(t, 1) : mParser.<fURI>pick(t, 1).s(coefficientOrOne(pick(t, 0)))) :
                opt(choice(seq(FuriRules.TYPE, of("://").not(),
                               of(":").repeat(2, Integer.MAX_VALUE)).pick(0), m_furi_coefficient().map(t -> {
                    try {
                        return baseType.p(coefficientOrOne(t));
                    } catch (Exception e) {
                        return baseType;
                    }
                })), baseType);
    }

    public static Parser m_vid_postfix() {
        // A BRACKETED VID READS ITS QUERY (Marko, 2026-12-01), as the > closes it: the writer brackets every uri that
        // carries one (ObjmtronSerializer.requiresQuoting). A bare vid reads none, as a ? after it is the is sugar; a
        // value and a type's name read theirs bare and bracketed alike
        return opt(seq(of('@'),
                       choice(seq(of('<'), m_furi_internal(BRACKETED_URI_CHAR, true, false, true, true), of('>')).pick(1),
                              m_furi(REDUCED_FURI_CHARS, true, false, false))).map(t -> pick(t, 1)), null);
    }

    public static Parser m_fail() {
        // fail::[outermost][middle]...[root cause]@vid — the brackets are
        // the failure stack, left to right: the leftmost bracket is the
        // fail's own message, each following bracket is one level of cause
        // (reading right gets you to the source of the fail). This mirrors
        // writeFail's rendering, so parse(write(fail)) preserves the stack.
        // A FAIL'S COUNT IS ITS POINT, written after its name (fail{3}::[…]) as writeFail writes a bulked fail, so the
        // fails a peer answers in bulk read back as fails (Marko, 2026-12-21)
        return seq(choice(of("fail"), of(Tokens.FAIL_TID.toString())), opt(m_furi_coefficient(), null), of("::"),
                   seq(of('[').trim(), m_obj(), of(']').trim()).map(t -> pick(t, 1)).plus(), FuriRules.VID_POSTFIX).map(t -> {
            final Object test = pick(t, 3);
            final List<Obj> objs = test instanceof List ? ((List) test) : List.of((Obj) test);
            final int n = objs.size();
            // build inside-out: the last bracket is the root cause;
            // each preceding bracket becomes the outer fail of the
            // one built so far
            // A LEVEL'S MESSAGE IS THE STR'S VALUE when the bracket holds a str (what writeFail emits, so
            // any diagnostic text can travel); the older raw written form — fail::[a] — still reads through the
            // obj's own text, so both parses agree on the message a reader sees.
            MTronException chain = MTronException.of(messageOf(objs.get(n - 1)));
            for (int i = n - 2; i >= 0; i--) chain = MTronException.of(chain, messageOf(objs.get(i)));
            return fail(chain).p(coefficientOrOne(pick(t, 1))).vid(pick(t, 4));
        });
    }

    private static String messageOf(final Obj level) {
        return level.isStr() ? level.strValue() : level.toString();
    }

    public static Parser m_bool() {
        return seq(m_type_prefix(Tokens.BOOL_TID), of("true").trim().or(of("false").trim()),
                   opt(m_value_span(), cInt.ONE()), FuriRules.VID_POSTFIX).token().map((Token token) -> {
            final List<?> t = token.getValue();
            return bool(pick(t, 1).equals("true"), proto(mParser.<fURI>pick(t, 0).s(pick(t, 2)), pick(t, 3), token),
                        pick(t, 3));
        });
    }

    public static Parser m_bytes() {
        return seq(m_type_prefix(Tokens.BYTES_TID), of("0x"), choice(digit(), anyOf("abcdefABCDEF")).plus().flatten(),
                   opt(m_value_span(), cInt.ONE()), FuriRules.VID_POSTFIX).token().map((Token token) -> {
            final List<?> t = token.getValue();
            return bytes(ByteBuffer.wrap(HexFormat.of().parseHex(mParser.<String>pick(t, 2))),
                         proto(mParser.<fURI>pick(t, 0).s(pick(t, 3)), pick(t, 4), token), pick(t, 4));
        });
    }

    public static Parser m_int() {
        return seq(m_type_prefix(Tokens.INT_TID),
                   seq(opt(of('-'), '+'), choice(of('0'), digit().plus())).flatten().trim(),
                   opt(m_value_span(), cInt.ONE()), FuriRules.VID_POSTFIX).token().map((Token token) -> {
            final List<?> t = token.getValue();
            return jnt(Long.parseLong(pick(t, 1).toString()), proto(mParser.<fURI>pick(t, 0).s(pick(t, 2)), pick(t, 3), token),
                       pick(t, 3));
        });
    }

    public static Parser m_real() {
        return seq(m_type_prefix(Tokens.REAL_TID),
                   seq(opt(of('-'), '+'), choice(of('0'), digit().plus()), of('.'), digit().plus(),
                       opt(seq(of("E"), opt(of("-"), ""), digit().plus()), "")).flatten().trim(),
                   opt(m_value_span(), cInt.ONE()), FuriRules.VID_POSTFIX).token().map((Token token) -> {
            final List<?> t = token.getValue();
            return new MReal(Double.parseDouble(pick(t, 1).toString()),
                             proto(mParser.<fURI>pick(t, 0).s(pick(t, 2)), pick(t, 3), token), pick(t, 3));
        });
    }

    public static Parser m_str() {
        final Parser sqInner = noneOf("'\\").or(of("\\").seq(any()));
        final Parser dqInner = noneOf("\"\\").or(of("\\").seq(any()));
        // A LABEL NAMES A QUOTE THAT OPENED: each rule labels only what follows its opening delimiter. Labeled
        // whole, the triple quote (tried first) claimed every failure where a string could have started, so a <…>
        // nested in a query value read "unclosed triple-quote". A double quote never opens with """: that is an
        // unclosed triple quote, which would otherwise read as the empty string "" and then an unclosed double quote.
        final Parser singleQuote = seq(of('\''), labeled(seq(sqInner.starLazy(of('\'')), of('\'')),
                                                         "unclosed single-quote — missing closing '''")).flatten()
                .map(t -> unescape(t.toString().substring(1, t.toString().length() - 1)));
        final Parser doubleQuote = seq(of('"'), of("\"\"").not(), labeled(seq(dqInner.starLazy(of('"')), of('"')),
                                                                          "unclosed double-quote — missing closing '\"'")).flatten()
                .map(t -> unescape(t.toString().substring(1, t.toString().length() - 1)));
        final Parser tripleQuote = seq(of('"').repeat(3, 3),
                                       labeled(seq(any().starLazy(of('"').repeat(3, 3)), of('"').repeat(3, 3)),
                                               "unclosed triple-quote — missing closing '\"\"\"'")).flatten()
                .map(t -> t.toString().substring(3, t.toString().length() - 3));
        return seq(m_type_prefix(Tokens.STR_TID), choice(tripleQuote, singleQuote, doubleQuote),
                   opt(m_value_span(), cInt.ONE()), FuriRules.VID_POSTFIX).token().map((Token token) -> {
            final List<?> t = token.getValue();
            return new MStr(mParser.pick(t, 1), proto(mParser.<fURI>pick(t, 0).s(pick(t, 2)), pick(t, 3), token), pick(t, 3));
        });
    }

    /**
     * The escapes a single- or double-quoted string decodes: {@code \\}, {@code \'} and {@code \"} — exactly the
     * three the writer emits when no delimiter is safe. Any other {@code \x} is kept as the two characters it was
     * written as, so a regex's {@code \s} and a path's {@code C:\temp} still say what they say. A triple-quoted
     * string is raw: it is the form for code and documents, which carry backslashes by the dozen.
     */
    private static String unescape(final String text) {
        final StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if ('\\' == c && i + 1 < text.length() &&
                    ('\\' == text.charAt(i + 1) || '\'' == text.charAt(i + 1) || '"' == text.charAt(i + 1)))
                sb.append(text.charAt(++i));
            else sb.append(c);
        }
        return sb.toString();
    }

    public static Parser m_uri() {
        // A SPAN AFTER THE BRACKETS IS A POWER (Marko, 2026-11-24): <w>{n} is the path concatenated n times, a negative
        // span its converse, and a span range the sum of its powers (Marko, 2026-12-15: <left>{3,5} is left/left/left +
        // left/left/left/left + left/left/left/left/left, the zeroth power the unit <>, an open range refused but on the
        // hole), realized here by Uri.Helper.power, before the uri is made, so a vid stores the power (a span a uri takes
        // later is realized by MUri). Inside the brackets a data segment takes its point before its name and its span
        // after it. FuriRules.ADDRESS retains the type and instruction written form for signatures.
        return seq(m_type_prefix(Tokens.URI_TID),
                   choice(seq(of('<').and(), FuriRules.URI_VALUE, opt(m_furi_coefficient(), null)).map(
                                  t -> null == pick(t, 2) ? pick(t, 1) :
                                          Uri.Helper.power(pick(t, 1), cInt.of(mParser.<String>pick(t, 2)))),
                          FuriRules.URI_VALUE), FuriRules.VID_POSTFIX).token().map((Token token) -> {
            final List<?> t = token.getValue();
            return mParser.<fURI>pick(t, 0).isZero() ? noobj() : new MUri(pick(t, 1), proto(pick(t, 0), pick(t, 2), token), pick(t, 2));
        });
    }

    /**
     * THE TID A VALUE LITERAL IS BUILT WITH. A LITERAL IS CONSTRUCTED BY THE INSTRUCTION THAT TAKES IT, NOT BY THE READ
     * (Marko, 2026-12-26): a program read marks a literal with a type other than a base type, or a {@code @vid},
     * {@code ?proto} (Tokens.PROTO), valued where the literal starts in the source ({@code line,col}), and building a
     * marked literal runs nothing: its type's constructor, its predicate and its write wait for its construction
     * ({@link Obj.Helper#construct(Obj)}). A value read ({@link #parseValue}) and a rule run outside a read leave a
     * literal unmarked, to be built as it is read, as is a reply a client reads ({@link Obj.Helper#SELF_VID} bound),
     * whose values the machine that sent it constructed. A poly with a marked literal in it is not marked itself: only
     * its own type or vid marks it.
     */
    private static fURI proto(final fURI tid, final fURI vid, final Token token) {
        final Read read = READ.isBound() ? READ.get() : null;
        if (null == read || read.value() || Obj.Helper.SELF_VID.isBound()
                || (null == vid && Tokens.BASE_TYPES.contains(tid.big().basePath())))
            return tid;
        // a rule run on a text of its own (not the read's) gives no location
        final String text = token.getBuffer();
        if (text != read.source().text())
            return tid.q(Tokens.PROTO, "");
        // the literal starts at its first character, past the whitespace a rule's trim read before it
        int start = token.getStart();
        while (start < token.getStop() && Character.isWhitespace(text.charAt(start)))
            start++;
        final int[] at = Token.lineAndColumnOf(read.source().original(), read.source().toOriginal(start));
        return tid.q(Tokens.PROTO, at[0] + "," + at[1]);
    }

    public static Parser m_rel() {
        return rel_parser;
    }

    public static Parser m_lst() {
        return lst_parser;
    }

    public static Parser m_rec() {
        return rec_parser;
    }

    public static Parser m_type() {
        // a type literal has two coefficient places, {span}int{point}::T, and none after the ::T: int::T{3} once
        // named the type /m/type{3}, a count no algebra reads (Marko, 2026-11-18: "We should not allow it to parse
        // until (and if) we find how it incorporates algebraically into mtron")
        final Parser slot = seq(of('['), opt(m_obj(), null), of(']')).pick(1);
        final Parser declarations = seq(of('[').trim(), opt(m_inst_c().separatedBy(of(',').trim()), List.of()),
                                        of(']').trim()).pick(1);
        // Each slot follows its predecessor. An absent constructor before declarations is written [].
        final Parser slots = seq(slot, opt(seq(slot, opt(declarations, List.of())),
                                           Arrays.asList(null, List.of())));
        return seq(new TypeCoefficientParser(m_type_prefix(null)), of('T'),
                   opt(slots, Arrays.asList(null, Arrays.asList(null, List.of()))), FuriRules.VID_POSTFIX).map(t -> {
            final fURI tid = pick(t, 0).toString().equals("noobj") ? NOOBJ_TID : pick(t, 0);
            final fURI vid = pick(t, 3);
            final List<?> fields = pick(t, 2);
            final List<?> tail = pick(fields, 1);
            final List<Inst> insts = mParser.<List<Object>>pick(tail, 1).stream()
                    .filter(Inst.class::isInstance).map(Inst.class::cast)
                    .map(inst -> inst.hasDom() ? inst : inst.tid(inst.tid().dom(vid == null ? tid : vid)).asInst())
                    .toList();
            // A TYPE LITERAL IS CONSTRUCTED AS IT IS READ, a program's too (Marko, 2026-12-26): one text is a
            // declaration as a statement (int::T[?>0]@nat registers nat) and a binder in a pattern
            // (?(plus(int::T@A).mult(A::T)), a rewrite's >>=[iden(int::T@n)...]), which a matcher reads as a type
            return T(Triplet.with(pick(fields, 0), pick(tail, 0), insts), tid, vid);
        });
    }

    /**
     * One element of a fluent chain: an instruction, optionally introduced by the dot that
     * separates it — or a bare value after a dot, which is a {@code map} of that value.
     * <p>
     * {@code 1.plus(2).445.plus(4)} parses to {@code start(1).plus(2).map(445).plus(4)}. A value
     * in the middle of a chain has nowhere else to go, and "apply this constant" is exactly
     * what {@code map} means, so the surface form needs no new concept — only a place in the
     * chain for a non-inst obj. The dot is REQUIRED on that branch: whitespace adjacency is not
     * a chain, so {@code 1 2} must stay an error rather than becoming {@code start(1).map(2)}.
     */
    private static Parser m_chain_element() {
        // '.' is the ring's multiplication; '{a,b}' is the ring's addition. A brace after
        // the dot is therefore a BRANCH, on the same footing as the dot rather than a
        // sugar: 1.plus(2).{plus(4),plus(10)} is 1.plus(2).branch(plus(4),plus(10)).
        final Parser branch = seq(of('{').trim(),
                                  labeled(m_obj().separatedBy(of(',').trim()), "a branch — objs separated by ',' inside '{...}'"),
                                  of('}').trim()).map(t -> instB(BRANCH_INST_TID,
                                                                 lst(((List<Object>) pick(t, 1)).stream().filter(part -> part instanceof Obj)
                                                                             .filter(part -> !((Obj) part).isNoObj()).map(part -> (Obj) part).toList())));
        return choice(
                // '..' IS THE MAP INFIX (Marko, 2026-11-29): a non-inst obj has no inst to run, so it is applied by
                // map — x..a is x.map(a). A brace stays the branch's (1..{a,b} is 1.{a,b}), so this never takes one
                seq(of("..").trim(), of('{').trim().not(), m_obj(false)).map(
                        t -> instB(MAP_INST_TID, lst(mParser.<Obj>pick(t, 2)))),
                seq(opt(of('.').trim(), null), m_inst()).map(t -> pick(t, 1)),
                // A SPAN ON A BRANCH IS A RUN OF THE BRANCH (Marko, 2026-11-10), as a span on any instruction is its
                // run: 1.{2}{plus(34),plus(34),plus(34)} is 1.{2}branch(plus(34),plus(34),plus(34)), (a + a + a)^2,
                // {9}69. Tried before the bare brace, which would read {2} as a branch of the one value 2
                seq(of('.').trim(), m_furi_coefficient(), branch).map(t -> mParser.<Inst>pick(t, 2)
                        .tid(mParser.<Inst>pick(t, 2).tid().s(coefficientOrOne(pick(t, 1))))),
                seq(of('.').trim(), branch).map(t -> pick(t, 1)), seq(of('.').trim(), m_obj(false)).map(t -> {
                    final Obj value = pick(t, 1);
                    // branch one already had its chance: never double-wrap an inst a wider
                    // grammar change may now allow here
                    return value.isInst() || value.isCode() ? value : instB(MAP_INST_TID, lst(value));
                }));
    }

    public static Parser m_code() {
        // only a typed prefix (code{2}::…) is the code's own: a bare leading coefficient is the first instruction's
        // span (m_inst_furi), so it is not read here as the code's coefficient
        // A TYPE PREFIX THAT LEADS NO CHAIN IS NOT ONE: the code's own type (code{2}::…) is read first, and when no
        // chain follows it, the chain is read from the same place without it. A wrap sugar's head reads like a prefix:
        // before this, _/knows::[…]\_ took _/knows for the code's type and failed
        // (docs/design/smooth-crumple-relations.md)
        // A CODE IS ITS CHAIN, one element at least and no brackets around it (Marko, 2026-11-24: the |[…]| brackets
        // are gone, and an empty code is the unit, written id())
        final Parser prefixed = seq(seq(FuriRules.TYPE, of("://").not(),
                                        of(":").repeat(2, Integer.MAX_VALUE)).pick(0), m_chain_element().plus(), FuriRules.VID_POSTFIX);
        final Parser plain = seq(of("").map(t -> Tokens.CODE_TID), m_chain_element().plus(), FuriRules.VID_POSTFIX);
        return choice(prefixed, plain).map(t -> {
            // a span stays on its instruction, a run that applying it traversals (Inst.Helper.runs), and a zero span
            // is id() (Marko, 2026-11-16): {0}plus(1) is plus(1) to the zero, the identity. The point stays
            // (Marko, 2026-11-17): {0}plus{3}(1) is c·f⁰, id{3}(), and {0}plus{0}(1) is the zero
            final List<Object> elements =
                    mParser.<List<Object>>pick(t, 1).stream().map(e -> e instanceof Obj obj ? zeroSpanIsId(obj) : e)
                            .toList();
            return elements.size() == 1 ? elements.getFirst() : new MCode(
                    (List) startAfterEnd(elements.stream().filter(x -> x instanceof Inst).map(x -> (Inst) x).toList()),
                    pick(t, 0), pick(t, 2)).tryToInst();
        });
    }

    public static Parser m_inst() {
        return sugar_parser.or(inst_parser);
    }

    /// //////////////////////////////////////////////////////////////////////////////////////////
    /// ///////////////////////////////////// SUGAR PARSERS //////////////////////////////////////
    /// //////////////////////////////////////////////////////////////////////////////////////////

    /**
     * A PREFIX SUGAR'S PARENS GROUP ITS WHOLE ARGUMENT (Marko, 2026-12-12): {@code (} and {@code )} are grouping and
     * demarcation, so everything between them is the one argument, read as an instruction call reads its argument
     * ({@link #m_call_prefix(Parser, fURI)}). That admits a value head and the chain after it:
     * {@code a/b/d/c.<<(c/d.conv())} is {@code lshift(c/d.conv())}, which the old {@code obj_rel_back_parser} could not
     * read — a code cannot BEGIN with a value, since its first element is an instruction and only an element after a
     * dot may be a value. Bare, the sugar still takes the one obj and the chain after it is the caller's:
     * {@code a/b/d/c.<<c/d.conv()} is {@code lshift(c/d).conv()}. An empty group is no argument.
     */
    private static Parser sugar_args(boolean endToken) {
        if (endToken) return m_paren_wrap(obj_rel_back_parser);
        // the opener is '(' not followed by ')' — an empty group is no argument
        return choice(seq(seq(of("(").trim(), of(")").not()).pick(0), m_call_prefix(MAP_INST_TID),
                          of(")").trim()).map(t -> pick(t, 1)),
                      obj_rel_back_parser2);
    }

    private static Parser sugar_call_query(final boolean allowBareFlag) {
        final Parser query = seq(FuriRules.QUERY, of('(').trim().and()).pick(0);
        // +?eq(1) already means plus(isa(eq(1))). A lone flag or empty query has exactly that
        // written form. Dereference has accepted the full named-call grammar since its original query form.
        final Parser predicate = seq(of('?'), opt(m_furi_query_key(), null), of('(').trim());
        return allowBareFlag ? query : seq(predicate.not(), query).pick(1);
    }

    private static Parser generate_sugar_parser(final List<fURI> instChain, final Parser startToken, final int argCount,
                                                final Parser endToken) {
        final fURI tid = instChain.getLast();
        final Parser start = startToken.trim();
        final Parser signature = seq(of('?'), m_furi_inst_dom_rng()).pick(1);
        final Parser close = endToken == null ? of("") : endToken.trim();
        final Parser query = sugar_call_query(tid.equals(FROM_INST_TID));
        final Parser call;
        if (endToken != null && argCount > 1) {
            // A two-argument wrap places one argument on each side of its closing token.
            call = seq(start, opt(query.or(signature), null), m_paren_wrap(obj_rel_back_parser), close,
                       m_paren_wrap(obj_rel_back_parser)).map(
                    t -> instB(tid.qString(pick(t, 1)), lst(rec(mParser.<Obj>pick(t, 2), mParser.<Obj>pick(t, 4)))));
        } else {
            final Parser ordinary =
                    argCount == 0 ? seq(start, opt(signature, null)).map(t -> MInst.instA(tid.qString(pick(t, 1)))) :
                            seq(start, opt(signature, null), sugar_args(endToken != null), close).map(
                                    t -> instB(tid.qString(pick(t, 1)), lst(laidArgsOf(tid, mParser.<Obj>pick(t, 2)))));
            final Parser queried = m_inst_b(seq(start, query).map(t -> tid.qString(pick(t, 1))));
            call = seq(queried, close).pick(0).or(ordinary);
        }
        if (instChain.size() == 1) return call;
        // The instruction taking the written arguments owns the query: ?>?hop=0(3) is is(gt?hop=0(3)).
        return call.map(t -> {
            Inst inst = (Inst) t;
            for (int i = instChain.size() - 2; i >= 0; i--) inst = instB(instChain.get(i), lst(inst));
            return inst;
        }).trim();
    }

    /// //////////////////////////////////////////////////////////////////////////////////////////
    /// //////////////////////////// PARSER HELPER UTILITY METHODS ///////////////////////////////
    /// //////////////////////////////////////////////////////////////////////////////////////////

    public static SequenceParser seq(final Parser... parsers) {
        return new SequenceParser(parsers);
    }

    public static OptionalParser opt(final Parser check, final Object otherwise) {
        return new OptionalParser(check, otherwise);
    }

    public static ChoiceParser choice(final Parser... parsers) {
        return new ChoiceParser(FURTHEST, parsers);
    }

    public static ChoiceParser choice(final List<Parser> parsers) {
        return new ChoiceParser(FURTHEST, parsers.toArray(new Parser[parsers.size()]));
    }

    /**
     * A parser that reports its own failure: the message written at the
     * expectation point — not the combinators' — is what survives to the
     * reporter, while the inner failure's position is preserved, so line:col
     * still points at where the attempt actually stopped.
     */
    /**
     * Declare what a rule expected. The message is the diagnostic: a {@link LabeledParser} reports
     * it at the position where the attempt actually died, so the farthest label is what reaches the
     * reader. Registering it here is what lets the formatter tell a designed sentence from a
     * PetitParser combinator dump WITHOUT a hardcoded list that silently stops matching when a new
     * label is added.
     */
    public static Parser labeled(final Parser inner, final String message) {
        LABELS.add(message);
        return new LabeledParser(inner, message);
    }

    /**
     * A closer: expected only because the rule needs its delimiter. Loses an equal-offset tie.
     */
    public static Parser labeledCloser(final Parser inner, final String message) {
        LABELS.add(message);
        CLOSERS.add(message);
        return new LabeledParser(inner, message);
    }

    /**
     * A BODY IS A SOURCE: {@code inst(){ a; b; c }} reads its statements as {@link #parse} reads a frame's, so a statement
     * after a ';' may start with a value. The body's own rule read one chain, and a ';' is end(), a chain element, so
     * only an instruction could follow it: {@code |inst(){ x -> [=>]; {0,1}.harvest() }} failed at the '{' while the
     * same statements parsed one per line. The first statement is the body's rule ({@code inner}); each one after it is
     * a frame's statement ({@code cachedExpressionParser}), read only once the one before it ended with end() ({@link
     * #endsStatement}), and the statements join as a frame's do ({@link #assemble}), so a body of one is unchanged.
     */
    private static final class StatementsParser extends Parser {

        private final Parser inner;

        private StatementsParser(final Parser inner) {
            this.inner = inner;
        }

        @Override
        public Result parseOn(final Context ctx) {
            Result last = this.inner.parseOn(ctx);
            if (last.isFailure()) return last;
            final List<Obj> statements = new ArrayList<>();
            statements.add(last.get());
            while (endsStatement(statements.getLast())) {
                final Result next = cachedExpressionParser.parseOn(last);
                if (next.isFailure() || next.getPosition() <= last.getPosition()) break;
                statements.add(next.get());
                last = next;
            }
            return last.success(assemble(statements));
        }

        @Override
        public Parser copy() {
            return new StatementsParser(this.inner.copy());
        }

        @Override
        public List<Parser> getChildren() {
            return List.of(this.inner);
        }

        @Override
        public void replace(final Parser source, final Parser target) {
            // immutable: the inner parser is fixed at construction
        }
    }

    private static final class LabeledParser extends Parser {
        private final Parser inner;
        private final String message;

        private LabeledParser(final Parser inner, final String message) {
            this.inner = inner;
            this.message = message;
        }

        @Override
        public Result parseOn(final Context ctx) {
            final Result r = this.inner.parseOn(ctx);
            if (r.isFailure()) return ctx.failure(this.message, r.getPosition());
            return r;
        }

        @Override
        public Parser copy() {
            return new LabeledParser(this.inner.copy(), this.message);
        }
    }

    public static CharacterParser none() {
        return CharacterParser.none();
    }

    public static <O> O pick(final Object list, int index) {
        try {
            return (O) ((List) list).get(index);
        } catch (final Exception e) {
            // designed text: the raw IndexOutOfBounds + a java List dump said
            // nothing about what went wrong in the parse structure
            throw MTronException.of(e, "token list end — asked for token %d of %d (a malformed parse structure)", index,
                                    ((List) list).size());
        }
    }

    // ── Packrat memoization ───────────────────────────────────────
    // petitparser-java 2.4.0 has no built-in .memoized(); we memoize the recursive
    // rules (the SettableParsers above) by (position) within a single parse run.
    // This turns the otherwise-exponential backtracking on nested rec/lst literals
    // into guaranteed-linear time (packrat parsing), without changing the grammar.
    // The cache is keyed by position and cleared by PARSE_GENERATION — bumped once per
    // top-level parse (prepare) — so a new parse run never sees a previous run's result,
    // even when two runs happen to share the same source string.
    public static boolean MEMOIZE = true;
    private static final AtomicInteger PARSE_GENERATION = new AtomicInteger();

    private static final class MemoizedSettableParser extends SettableParser {
        private final ThreadLocal<State> state = ThreadLocal.withInitial(State::new);

        MemoizedSettableParser() {
            super(SettableParser.undefined());
        }

        @Override
        public Result parseOn(final org.petitparser.context.Context context) {
            if (!MEMOIZE) return super.parseOn(context);
            final State s = this.state.get();
            final int generation = PARSE_GENERATION.get();
            // clear on a new top-level parse (the generation, bumped in prepare) OR a different buffer (a direct
            // m_obj().parse(...) call that never went through prepare) — either is a fresh parse run.
            if (s.generation != generation || s.buffer != context.getBuffer()) {
                s.cache.clear();
                s.generation = generation;
                s.buffer = context.getBuffer();
            }
            final int position = context.getPosition();
            final Result cached = s.cache.get(position);
            if (null != cached) return cached;
            final Result result = super.parseOn(context);
            s.cache.put(position, result);
            return result;
        }

        private static final class State {
            private int generation = -1;
            private String buffer;
            private final Map<Integer, Result> cache = new HashMap<>();
        }
    }
}
