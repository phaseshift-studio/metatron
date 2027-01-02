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

import studio.phaseshift.metatron.furi.c.cInt;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.Sugar;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.mach.type.instset.ModuleSource;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.util.MTronException;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.mInstSet.*;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instC;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * A machine component that happens to also be a Space.
 * <p>
 * The {@code Component} half is the model — an ISA is one of the five things a Machine is made of, beside
 * its compiler, processor, network and memory. The {@code Space} half is an accident of how importing was
 * implemented: {@code importInstSetStream} does {@code Machine.current().memory().addSpace(isa)}, so an ISA had to be a
 * Space to be reachable. Frame-scoping imports removes that need, and this declaration is where the two
 * descriptions meet in the meantime.
 */
public interface InstSet extends Space, Component.Prefix {

    /** Index the provider's instructions locally. Mounting them would expose one client's bodies to every peer. */
    static InstSet of(final List<Inst> instructions) {
        return of(instructions, List.of());
    }

    /** Retain the provider's rewrites when binding instructions to a local receiver. */
    static InstSet of(final List<Inst> instructions, final List<Inst> rewrites) {
        return of(instructions, rewrites, null);
    }

    /** An addressed provider can be imported into the current machine with its receiver already bound. */
    static InstSet of(final List<Inst> instructions, final List<Inst> rewrites, final fURI vid) {
        if (instructions.isEmpty() && rewrites.isEmpty()) return instset_noobj();
        return new AbstractInstSet(INSTSET_TID, vid) {
            @Override
            public void setup() {
                // The provider indexed its declarations at construction. Keep them local to this set.
            }

            {
                if (null != vid) this.jvm().put(uri(PATTERN), uri(ALL));
                this.jvm().put(uri(INST), lst(List.copyOf(instructions)));
                instructions.forEach(this::addInstruction);
                if (!rewrites.isEmpty()) {
                    this.jvm().put(uri(REWRITE), lst(List.copyOf(rewrites)));
                    rewrites.forEach(rule -> this.REWRITE_TABLE.put(rule.tid(), rule));
                }
            }
        };
    }

    public static InstSet instset_noobj() {
        return new AbstractInstSet(Map.of(), INSTSET_TID, null) {
        }.c(cInt.ZERO()).as();
    }

    Type INSTSET_TYPE = TypeBuilder.build().tid(REC_TID).vid(INSTSET_TID).isaPredicate(
                    rec(uri(PATTERN).maybe().asUri(), URI_TYPE, uri(CONST).maybe().asUri(), lst(T(ALL.maybe())),
                        uri(TYPE).maybe(), lst(T(ALL_STAR)).maybe(), uri(INST).maybe(), lst(INST_TYPE).maybe(),
                        uri(REWRITE).maybe(), lst(INST_TYPE).maybe(), uri(SUGAR).maybe(), lst(LST_TYPE).maybe(),
                        // the union's MEMBERSHIP: the imported ISAs, by vid, IN IMPORT ORDER (earlier = higher
                        // precedence). Declared here because it is what makes the union reflective — this is the field
                        // that answers "what are my insts, rewrites, sugars and types" without traversing the mounts.
                        uri(REFERENCE).maybe().asUri(), T(URI_TID.maybeSome()),
                        // THE NAMES: <short scheme> => <the vid it denotes> — what `import(/m/math, math)` binds, and the
                        // reason `math:cos` names /m/math/inst/cos. It lives HERE because a MOUNT is what gave the name: an
                        // ISA owns its own shorthand the way it owns its consts and insts, and memory holds no part of it.
                        uri(PREFIX).maybe().asUri(), rec(URI_TYPE, URI_TYPE),
                        // THE SMALL URIS, their version counter and the precedence among a small uri's big uris: returned by a
                        // machine's level, as its prefixes are, and never stored in the rec
                        uri(REDIRECT).maybe().asUri(), REC_TYPE, uri(REDIRECT_VERSION).maybe().asUri(), INT_TYPE,
                        uri(PRECEDENCE).maybe().asUri(), LST_TYPE)).constructor(arg -> declare(arg.asRec()))
            .refinement("an extension of space with structural requirements regarding obj construction",
                        "creates the instset and registers it with the global router")
            .slots(mutableMap(uri(PATTERN).maybe(),
                              "the address region the instset answers for (a union's: the deepest path its references lie beneath)",
                              uri(CONST).maybe(), "constants used across the instset", uri(TYPE).maybe(),
                              "types used to structure objs of the instset", uri(INST).maybe(),
                              "instructions associated with the types of the instset", uri(REWRITE).maybe(),
                              "code<=code instructions that capture the algebraic equalities of the instset", uri(SUGAR).maybe(),
                              "custom instruction syntax sugars given to the parser", uri(REFERENCE).maybe(),
                              "the referred instsets by vid, in import order (earlier takes precedence): a union's membership",
                              uri(PREFIX).maybe(),
                              "short scheme => the vid it denotes, as import(/m/math, math) binds it (math:cos names /m/math/inst/cos)",
                              uri(REDIRECT).maybe(),
                              "small uri => the big uris it may denote, uri{*}, the one it resolves to first (count => /m/inst/count), its own before its enclosing machine's: a small uri's row reads at redirect/<small>, and a write there replaces its big uris at that level",
                              uri(REDIRECT_VERSION).maybe(),
                              "the version counter of the small uris and the precedence: every write to either moves it, and no machine takes a write there",
                              uri(PRECEDENCE).maybe(),
                              "the instruction-set URIs a small uri of several big uris resolves under, in order, a /m big uri before any; the enclosing machine's until this level writes its own, noobj withdrawing it"))
            .desc("an aggregate of consts, types, insts, rewrites, and sugars structuring a domain of discourse")
            .create();

    fURI A = f("A");
    fURI B = f("B");
    fURI C = f("C");
    fURI D = f("D");
    fURI E = f("E");
    fURI F = f("F");
    fURI G = f("G");

    /**
     * The DECLARED read: what this instruction set's tables say about a pattern, with no lazy
     * materialization. A plain store answers exactly as {@code read} does; a union traversals its members with
     * this form, so a read that the machine makes as a FALLBACK (see {@code Machine.read}'s instset hop)
     * cannot cause work on the reader's behalf.
     */
    default Obj readDeclared(final fURI pattern) {
        return this.read(pattern);
    }

    void setup();

    /**
     * Refer to another instset — an import, held BY REFERENCE and never copied.
     * <p>
     * A plain store ignores this (the default): it is a {@link Space} holding its own structure and nothing else.
     * It is meaningful on an instset that is a UNION over the ones it imports, where this both records the
     * membership and fixes its precedence — earlier references are consulted first, after the own structure.
     */
    default InstSet refer(final InstSet isa) {
        return this;
    }

    /**
     * The instruction sets this vocabulary is composed of — for a plain store, itself and nothing else. The
     * machine's own instset (a union) traversals its levels: this level, its imports in import order, then the
     * enclosing machine's, each ISA once.
     * <p>
     * THIS IS THE ENUMERATION, and {@code Machine.current().instset()} is its interface: a consumer that wants "every
     * instruction set this machine uses" (a rewriter collecting rules, the category graph collecting morphisms, a
     * reflector listing the vocabulary) asks it HERE rather than scanning {@code memory().spaces()} for
     * {@code instanceof InstSet} — the vocabulary is the machine's, not the data index's, and the index entry is
     * the half of the old Router model that is slated to go.
     */
    default List<InstSet> members() {
        return List.of(this);
    }

    @Override
    fURI pattern();

    Set<Obj> consts();

    Set<Type> types();

    Set<Inst> insts();

    /**
     * ONE FAMILY OF {@link #insts()}: the contracts whose base path bimatches {@code op}'s
     * ({@link Typer.Helper#family}), in the order {@link #insts()} answers them — what a deduction scans for. A union
     * answers it from its memoized view, so the scan runs once per family and ISA version.
     */
    default List<Inst> insts(final fURI op) {
        return Typer.Helper.family(this.insts().stream(), op).toList();
    }

    Set<Inst> rewrites();

    /**
     * THE VERSION OF THIS LEVEL — a value that moves whenever what this level contributes to a union changes (its
     * {@link #insts()}, {@link #rewrites()}, {@link #types()}, {@link #consts()}, and the names its prefix table binds,
     * as a name bound or unbound changes how a compile aligns a written form): the next component version, kept only
     * when it is larger ({@link Component.Helper#advance}), so a union's version is the largest of its levels'
     * ({@link #version()}). Every
     * level's bump also advances the ISA version ({@code AbstractInstSet.isaVersion()}), the one number a union's
     * memoized views are read against.
     * <p>
     * It is the freshness signal a DERIVED VIEW carries: a consumer that memoizes an answer built from this level's
     * tables stores the version it read, and re-reads the tables only when the number it sees is not the one it
     * stored. The version lives HERE, on the level, because that is the only place the truth is available — a parent
     * cannot observe that a member's tables were written. {@code setup()} populates a member AFTER it was mounted
     * ({@code importInstSetStream} is {@code mount} then {@code setup}), and a later {@code write} migrates a rule
     * across levels by pattern. Without this signal a union has only two options and both are wrong: re-derive the
     * whole fold on every call, or cache on membership alone and keep serving an instruction set that has since changed.
     * <p>
     * A store whose contribution is CONSTANT answers {@code 0} forever. That is not "unknown" — it is "nothing here
     * ever changes", which is a claim a memo can rely on (see {@code noobjSpace}). Consumers compare versions for
     * EQUALITY, never for order, so any value that stops moving is a store they may memoize once.
     */
    long runtimeVersion();

    /**
     * BIND A SHORT NAME to a vid — the one act behind {@code import(/m/math, math)}, and the reason a prefixed
     * written form ({@code math:cos}) denotes the same resource as its aligned form ({@code /m/math/cos}).
     * <p>
     * Bound once, on purpose: an import name that silently retargeted would make every existing {@code math:…}
     * written form mean something else, so a rebind to a DIFFERENT vid is refused rather than obeyed. Unbinding is
     * {@link #unregisterPrefix(fURI)}, the deletion side of the same relation.
     *
     * @param prefix the short name, without the colon ({@code math} for {@code math:cos})
     * @param vid    the address the name denotes
     */
    @Override
    Obj registerPrefix(final fURI prefix, final fURI vid);

    /**
     * UNBIND a short name — the deletion side of {@link #registerPrefix(fURI, fURI)}, and the universal close applied
     * to a name: after it the written form denotes nothing rather than denoting somewhere else.
     *
     * @param prefix the short name to remove
     */
    @Override
    Obj unregisterPrefix(final fURI prefix);

    /**
     * RESOLVE a prefixed written form against this level's table, then the enclosing level's: {@code math:cos} becomes
     * {@code /m/math/cos}. A vid with no scheme, or one whose scheme names no bound prefix, is answered as its
     * coefficient-one form — the caller decides whether that is "unchanged" (see {@code Machine.Helper.align}).
     * <p>
     * The prefix supplies the ROOT only: the small uri inside it ({@code cos} in {@code math:cos}) is the short-name
     * table's to resolve ({@link #redirects}), which is why the two tables compose rather than compete.
     *
     * @param vid the address as written
     * @return the aligned address, or {@code vid}'s coefficient-one form when no prefix holds its scheme
     */
    @Override
    fURI alignPrefix(final fURI vid);

    /**
     * THE ENCLOSING LEVEL'S ISA, or null at the top — the chain the parental traversal follows. A frame's ISA is wrapped
     * over its parent's at {@code push} ({@code BasicInstSet} overrides this with its {@code previous}), so the same
     * ALGORITHM serves the ISA as serves the network's names: the slots differ (a scheme alias here, an authority
     * there), the traversal does not.
     */
    @Override
    default Component.Prefix previousLevel() {
        return null;
    }

    @Override
    default Component.Prefix on(final Machine machine) {
        return machine.instset();
    }

    /**
     * Whether any bound prefix DENOTES AN ANCESTOR of this address — the reason a redirect collision is expected
     * rather than reported: {@code math:cos} and {@code /m/math/cos} are one resource under two written forms, so the
     * routes that serve both are not a mistake. Only the diagnostic path reads this.
     *
     * @param target an address a redirect registered
     * @return whether some prefix's vid is a prefix of {@code target}
     */
    default boolean hasPrefixFor(final fURI target) {
        return false;
    }

    // ======================== small and big uris ========================

    /**
     * A SMALL URI'S BIG URI ({@code fURI.big()}): {@code count} to {@code /m/inst/count}, the written form as it is where
     * no small uri of the machine's instruction set covers it. The small uris are the machine's instruction set's (Marko,
     * 2027-01-01: {@code ::instset/redirect}, which its imports register), so an instruction set that is no machine's
     * level holds none.
     */
    default fURI big(final fURI vid) {
        return vid;
    }

    /**
     * A BIG URI'S SMALL URI ({@code fURI.small()}): {@code /m/inst/count} to {@code count}, the written form as it is
     * where no small uri is written for it.
     */
    default fURI small(final fURI vid) {
        return vid;
    }

    /**
     * THE BIG URIS a small uri may denote, this level's before its enclosing machine's: the whole list the precedence
     * chooses {@link #big}'s winner from. A prefix resolver knows the ROOT its small uri must resolve under
     * ({@code math:cos} must stay under {@code /m/math}), so "which of these big uris lives there" is the question it
     * asks, and {@code big}'s winner may belong to another instruction set entirely.
     *
     * @param small the small uri as written
     * @return the big uris it may denote; empty when it denotes none
     */
    default List<fURI> redirects(final fURI small) {
        return List.of();
    }

    /** Name a big uri by a small uri, at this level. */
    default void registerRedirect(final fURI small, final fURI big) {
    }

    /** A big uri a small uri no longer denotes, at this level. */
    default void unregisterRedirect(final fURI small, final fURI big) {
    }

    /**
     * NAME A URI BY ITS LAST SEGMENTS (Marko, 2026-12-27: "register a prefix using 3 parameters: the full uri to prefix,
     * the prefix value, the 'negative depth' at which the prefix value is applied"): the small uri is the uri's last
     * {@code depth} segments, after the prefix value when there is one, so {@code /tp3/modern/person/prop} at depth 2
     * is {@code person/prop}, and {@code tp3:person/prop} with the prefix value {@code tp3}.
     */
    default void registerPrefix(final fURI big, final String prefix, final int depth) {
        this.registerRedirect(Helper.shortName(big, prefix, depth), big);
    }

    /** Unname a uri named by {@link #registerPrefix(fURI, String, int)}. */
    default void unregisterPrefix(final fURI big, final String prefix, final int depth) {
        this.unregisterRedirect(Helper.shortName(big, prefix, depth), big);
    }

    default Set<Sugar> sugars() {
        return Set.of();
    }

    /**
     * The address→tid edge of this instset: given a vid, return the tid of the
     * obj stored at that vid — for a type, its refinement (parent); for a
     * constant, inst, or rewrite, the obj's own type.  Returns {@code null}
     * when the vid is unknown or a base type (vid == tid).  Address-only; does
     * not construct a {@link Type}.
     */
    default fURI vidToTid(final fURI vid) {
        return null;
    }

    class Helper {

        /**
         * The small uri {@link #registerPrefix(fURI, String, int)} registers: the uri's last {@code depth} segments, all
         * of them where it has fewer, after {@code prefix:} when a prefix value is given.
         */
        public static fURI shortName(final fURI big, final String prefix, final int depth) {
            final List<String> segments = big.segments();
            final String name = String.join("/", segments.subList(Math.max(0, segments.size() - depth), segments.size()));
            return f(null == prefix || prefix.isEmpty() ? name : prefix + ":" + name);
        }

        public static Inst rewriter(final fURI tid, final Function<Code, Code> rewrite) {
            return instC(tid.dom(CODE_TID).rng(CODE_TID.maybe()), lst(), (lhs, inst) -> rewrite.apply(lhs.asCode()));
        }

        /**
         * A rewrite that carries its RULES as its declared argument, a value rather than a type, so it resolves with its
         * rules bound and no type resolution takes place. The body reads them off the instruction it runs as, never off
         * the value it was built with, so the argument is the one source of its rules.
         */
        public static Inst rewriter(final fURI tid, final Rec rules, final BiFunction<Code, Rec, Code> rewrite) {
            return instC(tid.dom(CODE_TID).rng(CODE_TID.maybe()), lst(rules),
                         (lhs, inst) -> rewrite.apply(lhs.asCode(), inst.arg(0).asRec()));
        }

        /**
         * WHETHER A TYPE IS ONE OF A UNION'S, as the instruction sets declare them: the type named {@code type} is one of
         * the types the type named {@code union} is the union of ({@link Type#getUnionPredicate}), each resolved by its
         * name, the registry's own read (MType.T), never by the data they type (Marko, 2026-12-26: "You have the instset.
         * You simply query the instruction set. It's tiny."). A schema's {@code person/prop} is one of the terms of its
         * {@code V/prop}, so person names vertices.
         *
         * @param type  the name of the type asked about
         * @param union the name of the type it may be one of
         * @return whether one of the union's types is named {@code type}
         */
        public static boolean isMember(final fURI type, final fURI union) {
            return T(union).getUnionPredicate().stream().anyMatch(member -> type.equals(member.vid()));
        }
    }

    /*
     * @author Marko A. Rodriguez (http://markorodriguez.com)
     */
    @Retention(RetentionPolicy.RUNTIME)
    @interface JREService {
        String vid();

        class Helper {
            public static fURI vid(final Class<?> spec) {
                return f(spec.getAnnotation(JREService.class).vid());
            }

            public static void verifyClass(final Class<?> spec, final fURI vid) throws MTronException {
                if (!(!spec.isAnnotationPresent(JREService.class) || Helper.vid(spec).equals(vid))) {
                    throw MTronException.of("invalid service annotation for %s: %s (expected %s)", spec, vid,
                                            Helper.vid(spec));
                }
            }
        }
    }

    /// ///////////////////////////////////////////////////////////////////////////////////////

    static Stream<ServiceLoader.Provider<InstSet>> loadInstSetProvider(final fURI pattern) {
        return ServiceLoader.load(InstSet.class).stream().peek(p -> {
                    if (!p.type().isAnnotationPresent(JREService.class))
                        throw MTronException.of("an inst set without a service metadata located: %s",
                                                p.type().getCanonicalName());
                }).filter(p -> p.type().isAnnotationPresent(JREService.class))
                .filter(p -> f(p.type().getAnnotation(JREService.class).vid()).test(pattern));
    }

    /**
     * Build and mount a fresh instruction set from its declaration in the current machine.
     */
    static InstSet declare(final Rec declaration) {
        Sugar.declared(declaration.atDirect(uri(SUGAR)));
        final InstSet isa = new AbstractInstSet(declaration.jvm(), declaration.tid(), declaration.vid()) {
            @Override
            public void setup() {
                this.setup(true);
            }
        };
        mount(isa);
        isa.setup();
        return isa;
    }

    /**
     * MOUNT AN INSTRUCTION SET — the ONE access point a machine gets an ISA through: it is REFERRED into the machine's own
     * instset, which is where it lives (Marko, 2026-10-25: "Instsets shouldn't be in Memory as spaces (though they are
     * spaces). They should be in InstSet only."). It is NOT a space in memory's index, which holds data spaces alone —
     * but the addresses it holds stay routable: memory's lookup weighs the libraries the machine mounted against its
     * data spaces, and the most specific claimant answers and takes the write ("the most specific gains the write").
     * A space handed to {@code BasicMemory.addSpace} that is an instruction set is referred into the instset too (its
     * sugars are this access point's alone), so no caller can mount one as data; {@code removeSpace} unmounts it (no longer
     * routed, still a member).
     */
    static void mount(final InstSet isa) {
        Machine.current().instset().refer(isa);
        isa.sugars().forEach(mParser::addSugar);
    }

    static Stream<InstSet> importInstSetStream(final fURI vid) {
        return importInstSetStream(vid, null);
    }

    static Stream<InstSet> importInstSetStream(final Obj source, final fURI prefix) {
        if (source.isUri()) return importInstSetStream(source.uriValue(), prefix);
        if (!(source instanceof InstSet isa))
            throw MTronException.of("expected an instruction set or its address, got %s", source);
        final fURI vid = isa.vid();
        if (null == vid) throw MTronException.of("an imported instruction set requires a vid");
        final InstSet current = Machine.current().instset();
        if (null != prefix) current.registerPrefix(prefix, vid);
        if (current.members().stream().anyMatch(member -> vid.equals(member.vid()))) return Stream.empty();
        InstSet.mount(isa);
        isa.setup();
        return Stream.of(isa);
    }

    static Stream<InstSet> importInstSetStream(final fURI vid, final fURI prefix) {
        if (ModuleSource.isModule(vid)) {
            final ModuleSource module = ModuleSource.read(vid);
            final Obj declared = module.metadata().atDirect(uri(INSTSET));
            if (declared.isUri() && Machine.current().instset().members().stream()
                    .anyMatch(isa -> declared.uriValue().equals(isa.vid()))) {
                if (null != prefix) Machine.current().instset().registerPrefix(prefix, declared.uriValue());
                return Stream.empty();
            }
            final InstSet isa = module.load();
            if (null != prefix) Machine.current().instset().registerPrefix(prefix, isa.vid());
            InstSet.mount(isa);
            isa.setup();
            return Stream.of(isa);
        }

        // IMPORT IS "ENSURE MOUNTED" -- AN OPTIMIZATION, NEVER A PROTECTION. a provider whose
        // instruction set is already mounted in scope is skipped BEFORE it is instantiated (the
        // service annotation carries the vid), so re-running an import is observationally identical
        // to skipping it. that identity is what makes the skip sound: a mounted ISA's vocabulary is
        // not something a re-import may change -- a user redefinition belongs at the redefiner's own
        // level, shadowing the import, never written into it (seal-and-shadow) -- so there is nothing
        // a reload could restore. a caller that wants a FRESH instance unmounts the old one first,
        // which removes it from scope and makes the import real. the probe traversals the machine's vocabulary
        // (its instset's members, the enclosing machines' included), so a frame sees its enclosing machine's mounts.
        final Set<fURI> mounted =
                Machine.current().instset().members().stream().map(PlatonicObj::vid).filter(java.util.Objects::nonNull)
                        .collect(java.util.stream.Collectors.toSet());
        final List<ServiceLoader.Provider<InstSet>> providers = loadInstSetProvider(vid).toList();
        if (null != prefix) {
            // A prefix can name an instruction set mounted from mtron as well as one supplied by Java.
            if (providers.isEmpty() && mounted.stream().noneMatch(member -> member.test(vid)))
                throw MTronException.of("no instruction set at %s for prefix %s", vid, prefix);
            Machine.current().instset().registerPrefix(prefix, vid);
        }
        return providers.stream().filter(p -> !mounted.contains(JREService.Helper.vid(p.type())))
                .map(ServiceLoader.Provider::get).peek(InstSet::mount).peek(InstSet::setup); // setup
    }

    static void importInstSet(final fURI vid, final fURI prefix) {
        importInstSetStream(vid, prefix).forEach(isa -> {
            Graphitty.log(isa).info("loading instruction set: %s", isa.vidOrTid());
        });
    }

    public static void importInstSet(final fURI vid) {
        importInstSet(vid, null);
    }
}
