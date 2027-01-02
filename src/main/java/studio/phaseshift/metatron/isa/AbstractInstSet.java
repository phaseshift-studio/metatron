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

import studio.phaseshift.metatron.algebra.PendingWrites;
import studio.phaseshift.metatron.furi.QProc;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.m.mach.type.Component;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.Memory;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Cache;
import studio.phaseshift.metatron.isa.m.mach.type.compiler.process.Typer;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.*;
import studio.phaseshift.metatron.isa.m.type.impl.MInst;
import studio.phaseshift.metatron.isa.m.type.impl.ObjectMap;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.util.MTronException;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongFieldUpdater;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MObjs.objs;
import static studio.phaseshift.metatron.isa.m.type.impl.MRel.rel;
import static studio.phaseshift.metatron.isa.m.type.impl.MType.T;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

public abstract class AbstractInstSet extends AbstractSpace<Map<fURI, Set<? extends Obj>>> implements InstSet {

    private Machine machine;

    @Override
    public Machine machine() {
        return null == this.machine ? Machine.mach0() : this.machine;
    }

    @Override
    public void machine(final Machine machine) {
        this.machine = machine;
    }


    protected static final String[] EMPTY_STRING_ARRAY = new String[0];

    /// /////////////////////////////////////////////////////////////////////////////////////////

    protected final Map<fURI, Set<Inst>> INST_TABLE = Collections.synchronizedMap(new LinkedHashMap<>());
    protected final Map<fURI, Type> TYPE_TABLE = Collections.synchronizedMap(new LinkedHashMap<>());
    protected final Map<fURI, Obj> CONST_TABLE = Collections.synchronizedMap(new LinkedHashMap<>());
    protected final Map<fURI, Inst> REWRITE_TABLE = Collections.synchronizedMap(new LinkedHashMap<>());

    /**
     * THIS LEVEL'S VERSION — see {@link InstSet#runtimeVersion()}. One counter per level, and it only advances through
     * {@link #isaChanged()}, so the access points that can change what the instruction set answers are exactly the
     * call sites of that method: a write into the tables above ({@link #write}), the mount-time population in
     * {@link #setup()} together with the algebra it drains, and — on a level that is a UNION — a change of
     * membership, which {@code BasicInstSet} reports from {@code refer}, {@code unroute} and {@code previous}.
     * <p>
     * The PREFIX table is counted too (Marko, 2026-12-26: "I think so"): a name is how an address is written, but a
     * compile aligns a written form through it (Component.Prefix.Helper.align, {@code math:cos} to
     * {@code /m/math/inst/cos}), so a code kept after the name was bound must not outlive its unbinding or a
     * rebinding. A name bound or unbound moves the version, as the network's prefix table moves the network's.
     */
    private volatile long runtimeVersion = 0L;

    private static final AtomicLongFieldUpdater<AbstractInstSet> RUNTIME_VERSION_FIELD =
            AtomicLongFieldUpdater.newUpdater(AbstractInstSet.class, "runtimeVersion");

    /**
     * THE ISA VERSION — every level's {@link #isaChanged()} in this JVM, counted together. A union's view (the merge
     * {@code BasicInstSet} answers its kind accessors with) is a function of every level it traversals, and a parent cannot
     * observe that a member's tables were written, so the union memoizes against this one number: a change at any level
     * retakes every view, and an unchanged instruction set answers from the memo. Changes are rare next to lookups (a
     * setup, a declaration, a database collection's type inferred on its first read), so one coarse number costs one
     * merge per change and a read per lookup.
     */
    private static final AtomicLong ISA_VERSION = new AtomicLong();

    public static long isaVersion() {
        return ISA_VERSION.get();
    }

    @Override
    public long runtimeVersion() {
        return this.runtimeVersion;
    }

    /**
     * THE INSTRUCTION SET'S VERSION as a component ({@link Component#version()}): a set that is not a union is its own
     * level, so its version is the level's ({@code BasicInstSet} answers the largest of its members')
     */
    @Override
    public long version() {
        return this.runtimeVersion;
    }

    @Override
    public void changed() {
        this.isaChanged();
    }

    /**
     * SAY THAT THIS LEVEL'S INSTRUCTION SET CHANGED — the single bump, so the counter cannot advance without a caller
     * saying why, and a new mutating access point has one call to add rather than a field to find.
     * <p>
     * The level takes the next component version ({@link Component.Helper#advance}) and only then is the ISA version
     * moved, so a union that sees the ISA version move reads the level's new version when it folds its members'. Two
     * racing bumps of one level each take their own number and the level keeps the larger, so a union's fold, the
     * largest of its levels', never returns to a number a memo stored.
     */
    protected void isaChanged() {
        Component.Helper.advance(this, RUNTIME_VERSION_FIELD);
        ISA_VERSION.incrementAndGet();
    }

    // ======================== the names ========================

    /**
     * THE NAMES this vocabulary answers to: {@code <short scheme> => <vid>} — what {@code import(/m/math, math)}
     * binds, and the reason {@code math:cos} denotes {@code /m/math/inst/cos}.
     * <p>
     * It lives with the ISA because a MOUNT is what gave the name: an instruction set owns the shorthand it was
     * imported under the way it owns its consts and insts, and memory mounts nothing and names nothing.
     * <p>
     * A Java field, with the rec's {@code prefix} entry as its MIRROR, written on every change so
     * {@code *<::instset/prefix>} answers the relation the resolver actually uses. The mirror is a write, never the
     * source: the read path consults this map, exactly as the short names' table is consulted rather than its
     * projection at {@code *<::instset/redirect>}.
     */
    protected final ObjectMap<fURI, fURI> PREFIX_TABLE = new ObjectMap<>();

    /**
     * THIS LEVEL's own rows, from the map the RESOLVER reads — never from the rec: {@code BasicInstSet} overrides
     * {@code at}/{@code atDirect} to UNION the frame chain (so {@code *~::instset/reference} answers in a child), which
     * means no rec read can say "own only". The map can, and it is the source the mirror is written from; that is what
     * makes {@code inheritance is not a copy} true for the parental view.
     */
    @Override
    public Rec prefixes() {
        return this.PREFIX_TABLE.isEmpty() ? rec() : this.PREFIX_TABLE.toRec();
    }

    /**
     * BIND a short name to a vid. Bound once, on purpose — a rebind to a DIFFERENT vid is refused, because every
     * existing written form of that name would silently come to mean something else.
     */
    @Override
    public Obj registerPrefix(final fURI prefix, final fURI vid) {
        final fURI existing = this.PREFIX_TABLE.getRaw(prefix);
        if (null != existing && !Objects.equals(vid, existing))
            throw MTronException.of("%s prefix already bound: %s + %s", prefix, vid, existing);
        this.PREFIX_TABLE.putRaw(prefix, vid);
        this.at(uri(PREFIX), this.PREFIX_TABLE.toRec(), MUTABLE);
        // a name newly bound changes how a compile aligns a written form (the version's PREFIX paragraph); one bound again
        // to the address it denotes changes nothing
        if (null == existing)
            this.isaChanged();
        LOG.info("prefix {{b}}%s {{g}}=> {{b}}%s{{X}} registered", prefix, vid);
        return uri(vid);
    }

    /**
     * UNBIND a short name — the deletion side of {@link #registerPrefix}, and the universal close applied to a name:
     * after it the written form denotes nothing rather than denoting somewhere else.
     */
    @Override
    public Obj unregisterPrefix(final fURI prefix) {
        final fURI bound = this.PREFIX_TABLE.getRaw(prefix);
        this.PREFIX_TABLE.computeRaw(prefix, (k, v) -> null);
        // THE FIELD GOES WHEN THE LAST NAME DOES, rather than standing as an empty rec that says "names were here"
        this.at(uri(PREFIX), this.PREFIX_TABLE.isEmpty() ? noobj() : this.PREFIX_TABLE.toRec(), MUTABLE);
        // a name unbound changes how a compile aligns a written form; one never bound here changes nothing
        if (null != bound)
            this.isaChanged();
        LOG.info("prefix {{b}}%s{{X}} unregistered", prefix);
        return noobj();
    }

    /**
     * RESOLVE a prefixed written form: {@code math:cos} becomes {@code /m/math/inst/cos}.
     * <p>
     * THE MAPPING IS THE EFFECTIVE TABLE'S: the same parental traversal the network's names use, so a frame that binds
     * nothing still resolves the root's shorthand and its own row shadows it. The PREFIX supplies the ROOT; the
     * short name is then PLACED inside that vocabulary, because {@code cos} lives at {@code /m/math/inst/cos}, not
     * {@code /m/math/cos}, and only the machine's short names know where ({@link InstSet#redirects}). The mapping and the resolution are the two
     * phases of the one resolver ({@link Component.Prefix.Helper#align(Machine, fURI)}).
     * <p>
     * The table value supplies only the root (or the big uri it resolves to): the COEFFICIENT, POLY and QUERY are the caller's
     * and ride the substitution, so {@code math:e{3}} stays {@code /m/math/e{3}} and a query survives.
     */
    @Override
    public fURI alignPrefix(final fURI vid) {
        final fURI readableVID = vid.one();
        if (!readableVID.hasScheme()) return readableVID;
        final Obj prefix = Component.Prefix.Helper.effectivePrefix(this, f(readableVID.scheme()));
        if (!prefix.isUri()) return readableVID;
        final fURI prefixed = prefix.uriValue();
        final fURI suffix = readableVID.scheme(null);
        // THE SHORT NAMES ARE THE MACHINE'S (::instset/redirect), and this is a question for them rather than a copy
        // of them: the winner big() would return answers "where does this name live", which is the wrong question when
        // the asker already knows the root it must live under.
        final Machine current = Machine.current();
        final List<fURI> routes = null == current ? List.of() : current.instset().redirects(suffix);
        final Optional<fURI> target =
                routes.stream().filter(r -> r.hasPrefix(prefixed.toString())).findFirst();
        return Component.Prefix.Helper.substitute(
                target.orElse(prefixed), vid, target.isPresent() ? "" : suffix.pathString());
    }

    /**
     * Whether some bound prefix denotes an ancestor of {@code target} — see {@code InstSet#hasPrefixFor}.
     */
    @Override
    public boolean hasPrefixFor(final fURI target) {
        for (final Obj value : this.PREFIX_TABLE.values()) {
            if (value.isUri() && target.hasPrefix(value.uriValue())) return true;
        }
        return false;
    }

    @Override
    public boolean isResolved(boolean nested) {
        return super.isResolved(nested);
    }

    protected boolean checkPattern(final Obj obj) {
        if (obj.isInst()) {
            if (obj.tid().isAbsolute() && !obj.tid().polyLess().test(this.pattern())) {
                LOG.debug("migrating inst at {{b}}%s{{X}} to respective instset: %s", obj.tid(), obj);
                return false;
            }
        } else if (null != obj.vid() && obj.vid().isAbsolute() && !obj.vid().test(this.pattern())) {
            LOG.debug("migrating obj at {{b}}%s{{X}} to respective instset: %s", obj.vid(), obj);
            return false;
        }
        return true;
    }

    protected boolean checkDepth(final Obj obj, final fURI requiredPrefix) {
        // TODO: may not want this -- depends on inst set bleed through
        if (false && null != obj.tid() && !obj.tid().hasPrefix(requiredPrefix.toString())) {
            LOG.warn("obj at %s must have prefix at %s: (ignoring) %s", obj.tid(), requiredPrefix, obj);
            return false;
        }
        return true;
    }

    private static Map<Obj, Obj> addMetaQProcs(final Map<Obj, Obj> jvm) {
        if (jvm.containsKey(uri(QPROC))) {
            Obj qprocs = jvm.get(uri(QPROC));
            if (qprocs.isFail() || qprocs.isNoObj()) jvm.put(uri(QPROC), lst(QCollection.docQ(), QCollection.decQ()));
            else {
                if (qprocs.lstValue().stream().noneMatch(q -> q.tid().equals(QCollection.DOCQ_TID)))
                    qprocs.lstValue().add(QCollection.docQ());
                if (qprocs.lstValue().stream().noneMatch(q -> q.tid().equals(QCollection.DECQ_TID)))
                    qprocs.lstValue().add(QCollection.decQ());
            }
        } else {
            jvm.put(uri(QPROC), lst(QCollection.docQ(), QCollection.decQ()));
        }
        return jvm;
    }

    public AbstractInstSet(final Map<Obj, Obj> jvm, final fURI tid, final fURI vid) {
        // addMetaQProcs WRITES the qprocs into the map it is handed, so give it a mutable copy:
        // a caller supplying an immutable map (the schema-less instset fallback instset_noobj(),
        // reached via SchemaSpace -> tbleSpace.directReader) otherwise throws
        // UnsupportedOperationException before the instset is ever constructed.
        super(new LinkedHashMap<>(), addMetaQProcs(new LinkedHashMap<>(jvm)), tid, vid);
        this.sugars().forEach(mParser::addSugar);
    }

    public AbstractInstSet(final fURI tid, final fURI vid) {
        super(new LinkedHashMap<>(), new LinkedHashMap<>(), tid, vid);
    }

    @Override
    public void setup() {
        this.setup(false);
    }

    /**
     * Set up the vocabulary. An mtron declaration keeps its entries in the declaring set so a shared operation
     * can see an overload through the current frame's instruction set without adding it to an enclosing frame.
     */
    protected final void setup(final boolean keepDeclarations) {
        this.jvm().forEach((k, v) -> {
            if (k.equals(uri(CONST))) {
                v.lstValue().stream()
                        .filter(c -> checkDepth(c, this.tid.extend(CONST)))
                        // a vid-less const has no address to look up, and a null
                        // map key makes every readTables() on this set throw
                        .filter(c -> !Objects.isNull(c) && !Objects.isNull(c.vid()))
                        .forEach(c -> {
                            if (!keepDeclarations && !checkPattern(c)) Machine.write(c);
                            else {
                                CONST_TABLE.put(c.vid(), c);
                                this.registerDeclarationName(c.vid(), keepDeclarations);
                            }
                        });
            } else if (k.equals(uri(TYPE))) {
                final List<Obj> declarations = new ArrayList<>(v.lstValue());
                final List<fURI> vids = declarations.stream().map(Obj::vid).filter(Objects::nonNull).toList();
                boolean qualified = false;
                for (int i = 0; i < declarations.size(); i++) {
                    final Type type = declarations.get(i).asType();
                    if (!checkDepth(type, this.tid)) continue;
                    final Type bound = this.loadTypeInstructions(type, keepDeclarations);
                    if (bound != type) {
                        declarations.set(i, bound);
                        qualified = true;
                    }
                    if (!keepDeclarations && !checkPattern(bound)) Machine.write(bound);
                    else {
                        TYPE_TABLE.put(bound.vid(), bound);
                        this.registerDeclarationName(bound.vid(), typeDepth(bound.vid(), vids), keepDeclarations);
                        // A TYPE KEPT IN THE SET'S OWN TABLE IS REGISTERED ALL THE SAME (2026-12-27): no router write carries
                        // it, so the type graph is told as a write would tell it, and the label the set's own setup memoized
                        // for the name before it was here is retired (datetime_now's range made T(/m/math/datetime) a
                        // name without its predicate, and DatetimeTypeTest failed whenever the name was asked first)
                        Machine.current().memory().typeGraph().onWrite(bound.vid());
                    }
                }
                if (qualified) this.jvm().put(k, lst(declarations, v.tid(), v.vid()));
            } else if (k.equals(uri(INST))) {
                v.lstValue().stream()
                        .filter(i -> checkDepth(i, this.tid.extend(INST)))
                        .forEach(i -> this.loadInstruction(i.asInst(), keepDeclarations));
            } else if (k.equals(uri(REWRITE))) {
                v.lstValue().stream()
                        .filter(r -> checkDepth(r, this.tid.extend(INST).extend(REWRITE)))
                        .forEach(r -> {
                            if (!keepDeclarations && !checkPattern(r)) Machine.write(r.tid(), r);
                            else REWRITE_TABLE.put(r.tid(), r.as());
                        });
            }
        });
        Machine.current().memory().write(this.vid(), this);
        // the space is mounted: publish the writes its types queued in their builder (the type itself, its algebra at
        // ?decq, its documentation at ?docq) — a builder runs before any space exists, so the write is staged and
        // replayed here — AND record the instructions those types declared in THIS level's own `inst` list: the
        // declaration list is what attributes a contract to the set that provided it, which its ADDRESS cannot
        // (memory routes a cross-set declaration into another set's table).
        this.types().forEach(type -> TypeBuilder.drain(type, this));
        // THE SET'S OWN JURISDICTION IS ITS ADDRESS: publish every write still queued under it — a type, an
        // instruction or a declaration staged at (or below) this level, including the ones no `types()`/`insts()`
        // list names yet, since the queued write is what puts them in those lists.
        PendingWrites.drainUnder(this.vid());
        // THE MOUNT-TIME POPULATION IS THE VERSION'S POINT. Setup fills the tables directly (so no write access point above
        // sees it), migrates a pattern-less rule into the level that owns it, and drains the builders' algebra — all
        // of it arrival in this level AFTER the level became a union member. The bump is last so one number covers
        // every one of those access points, including the ones setup cannot know it triggered.
        this.isaChanged();
        // THE SET'S .mtron FILE, ONE TO ONE WITH ITS JAVA CLASS: ..isa.m.mach.machInstSet has ..isa/m/mach/mach.mtron,
        // written in src/main/mtron and packaged beside the class. It is evaluated at the end of this setup, once the
        // set's own tables are in place (a subclass's lines after super.setup() run later); a file that fails is
        // logged, not thrown, as every boot sets up /m/mach.
        final String mtron = this.getClass().getSimpleName().replaceFirst("InstSet$", "") + ".mtron";
        try (final InputStream source = this.getClass().getResourceAsStream(mtron)) {
            if (null != source)
                Machine.evaluate(new String(source.readAllBytes(), StandardCharsets.UTF_8)).stream()
                        .filter(Obj::isFail)
                        .forEach(fail -> LOG.error("unable to evaluate %s for %s: %s", mtron, this.vid(), fail));
        } catch (final Exception e) {
            LOG.error("unable to evaluate %s for %s: %s", mtron, this.vid(), e);
        }
    }

    private Type loadTypeInstructions(final Type type, final boolean keepDeclarations) {
        if (type.insts().isEmpty()) return type;
        final List<Inst> insts = new ArrayList<>();
        for (final Inst declared : type.insts()) {
            final fURI name = declared.tid().big();
            final fURI address = name.isRelative() && !name.hasScheme() ?
                    this.vid().extend(INST).extend(name).s(name.s()).p(name.p()) : name;
            final Inst bound = declared.tid().equals(address) ? declared : declared.clone().selfTID(address).asInst();
            this.loadInstruction(bound, keepDeclarations);
            insts.add(bound);
        }
        // A child imports these addresses even if it has different redirects for the source names.
        return type.clone(type.jvm().inject(2, List.copyOf(insts)), type.tid(), type.vid());
    }

    private void loadInstruction(final Inst inst, final boolean keepDeclarations) {
        if (!keepDeclarations && !checkPattern(inst)) Machine.write(inst.tid(), inst);
        else {
            this.addInstruction(inst);
            this.registerDeclarationName(inst.tid().basePath(), keepDeclarations);
        }
    }

    /**
     * AN INSTRUCTION, ITS BODY ASIDE, IS UNIQUE UP TO ITS SIGNATURE (Marko, 2026-12-26: tid[args]?dom&rng,
     * {@link Inst.Helper#signature}): an instruction whose signature is filed already replaces the filed one where it
     * stands, so a read answers one instruction per signature and never two that tie on everything but their bodies.
     * The signature states the argument types even where the tid does not, so
     * has?str{?}<=str's str and rec arguments are two instructions either way. Across levels and through the access points an
     * entry is still its {@link #identity}, the tid, which a rewrite's shadow shares with the rewrite it switches off
     */
    protected final void addInstruction(final Inst inst) {
        final fURI signature = Inst.Helper.signature(inst);
        INST_TABLE.compute(inst.tid().basePath(), (operation, insts) -> {
            if (null == insts) return new CopyOnWriteArraySet<>(List.of(inst));
            if (insts.stream().noneMatch(filed -> signature.equals(Inst.Helper.signature(filed)))) {
                insts.add(inst);
                return insts;
            }
            return new CopyOnWriteArraySet<>(insts.stream()
                                                     .map(filed -> signature.equals(Inst.Helper.signature(filed))
                                                             ? inst : filed)
                                                     .toList());
        });
    }

    private void registerDeclarationName(final fURI address, final boolean keepDeclarations) {
        this.registerDeclarationName(address, 1, keepDeclarations);
    }

    private void registerDeclarationName(final fURI address, final int depth, final boolean keepDeclarations) {
        if (!keepDeclarations || !address.isAbsolute() || address.test(this.pattern()))
            Machine.current().instset().registerPrefix(address, null, depth);
    }

    /**
     * A TYPE IS NAMED BY THE FEWEST LAST SEGMENTS NO OTHER TYPE OF THE SET ENDS IN (Marko, 2026-12-27): the property
     * types of a graph's labels all end in prop, /tp3/modern/person/prop and /tp3/modern/software/prop, so each is
     * named by its last two, person/prop, where each was named prop. A type whose last segment is its own keeps it as
     * its name, as every type did.
     */
    static int typeDepth(final fURI vid, final List<fURI> vids) {
        final List<String> segments = vid.segments();
        for (int depth = 1; depth < segments.size(); depth++) {
            final List<String> name = segments.subList(segments.size() - depth, segments.size());
            final int length = depth;
            if (vids.stream().noneMatch(other -> !other.equals(vid) && other.segmentLength() >= length
                    && other.segments().subList(other.segmentLength() - length, other.segmentLength()).equals(name)))
                return depth;
        }
        return segments.size();
    }

    @Override
    public Set<Obj> consts() {
        return new LinkedHashSet<>(new ArrayList<>(CONST_TABLE.values()));
    }

    @Override
    public Set<Type> types() {
        return new LinkedHashSet<>(new ArrayList<>(TYPE_TABLE.values()));
    }

    @Override
    public Set<Inst> insts() {
        return new LinkedHashSet<>(
                new ArrayList<>(INST_TABLE.values()).stream().flatMap(Set::stream).toList());
    }

    @Override
    public Set<Inst> rewrites() {
        return new LinkedHashSet<>(new ArrayList<>(REWRITE_TABLE.values()));
    }

    /**
     * WHAT A CANDIDATE <em>IS</em>: an inst is its tid (its dom/rng contract — two overloads of one name are two
     * candidates), a type or a const is its vid. A candidate carried as a rel is judged by the obj inside it,
     * because a non-node read wraps each hit as {@code uri => obj}. noobj is the zero inst (the halted monad), so an
     * actual instruction is told by {@code isObjInst}.
     */
    protected static fURI identity(final Obj candidate) {
        final Obj obj = candidate.isRel() ? candidate.asRel().second() : candidate;
        return obj.isObjInst() ? obj.tid() : obj.vid();
    }

    /**
     * THE DECLARATION TABLES READ THE LIVE TABLES (Marko, 2026-11-10): {@code rewrite}, {@code inst}, {@code type} and
     * {@code const} answer what this set holds now (a union answers its effective view, shadows among its rewrites),
     * and {@code <table>/<name>} the entries by that name, an entry named by its {@link #identity}. The rec's own entries
     * are the lists the set was declared with, which setup may have moved to another set and a write may have overridden
     * since, so an access point never answers them. Every other key is the rec's.
     */
    @Override
    public <O extends Obj> O at(final Obj key) {
        final List<String> segments = key.isUri() ? key.uriValue().resolve().segments() : List.of();
        final Set<? extends Obj> table = segments.isEmpty() || segments.size() > 2
                ? null
                : switch (segments.getFirst()) {
            case REWRITE -> this.rewrites();
            case INST -> this.insts();
            case TYPE -> this.types();
            case CONST -> this.consts();
            default -> null;
        };
        if (null == table) return super.at(key);
        return (O)
                (1 == segments.size()
                        ? lst(table.stream().map(entry -> (Obj) entry).toList())
                        : objs(table.stream()
                                       .filter(entry -> null != identity(entry)
                                               && segments.get(1).equals(identity(entry).name()))
                                       .map(entry -> (Obj) entry)));
    }

    @Override
    public fURI vidToTid(final fURI vid) {
        if (null == vid) return null;
        // type registry — the refinement edge (vid → parent tid); base types (vid == tid) have no parent
        final Type type = TYPE_TABLE.get(vid);
        if (null != type) {
            final fURI tid = type.tid();
            return (null == tid || type.vid().generalizes(tid)) ? null : tid;
        }
        // constants — keyed by vid
        final Obj constant = CONST_TABLE.get(vid);
        if (null != constant) return constant.tid();
        // rewrites — keyed by tid
        final Inst rewrite = REWRITE_TABLE.get(vid);
        if (null != rewrite) return rewrite.tid();
        // instructions — keyed by basePath
        final Set<Inst> insts = INST_TABLE.get(vid.basePath());
        if (null != insts) for (final Inst inst : insts) if (matchesSignature(inst.tid(), vid)) return inst.tid();
        return null;
    }

    @Override
    public void close() {
        final List<fURI> vids = this.types().stream().map(Obj::vid).filter(Objects::nonNull).toList();
        this.types().stream()
                .filter(t -> t.vid() != null)
                .filter(t -> t.vid().test(this.pattern()))
                .forEach(t ->
                                 Machine.current().instset().unregisterPrefix(t.vid(), null, typeDepth(t.vid(), vids)));
        this.consts().stream()
                .filter(c -> c.vid() != null)
                .filter(c -> c.vid().test(this.pattern()))
                .forEach(c ->
                                 Machine.current().instset().unregisterRedirect(f(c.vid().name()), c.vid()));
        this.insts().stream()
                .filter(i -> i.tid().polyLess().test(this.pattern()))
                .forEach(i ->
                                 Machine.current().instset().unregisterRedirect(f(i.tid().name()), i.tid()));
        this.rewrites().stream()
                .filter(r -> r.tid().polyLess().test(this.pattern()))
                .forEach(r ->
                                 Machine.current().instset().unregisterRedirect(f(r.tid().name()), r.tid()));
        super.close();
    }

    @Override
    public Obj read(final fURI pattern) {
        return this.readTables(pattern, true);
    }

    /**
     * THE DECLARED READ — this set's tables, and nothing else. A subclass may make {@link #read(fURI)} do
     * more than answer, as the schema instset a SchemaSpace kept until 2026-12-06 inferred a collection's type on
     * demand, which is right for a DELIBERATE read. This form never does, and it is what a FALLBACK read uses,
     * because a machine reaching for instruction memory after a data-memory miss must not cause work on
     * the reader's behalf. Measured: a logger's type lookup during tbleSpace's own construction traversed
     * into that instset's catalog traversal and hit a database connection that was not open yet.
     */
    public Obj readDeclared(final fURI pattern) {
        return this.readTables(pattern, false);
    }

    /**
     * THE TABLES, and nothing else — the one implementation both read forms share. It is PRIVATE on purpose:
     * a virtual delegation from {@code read} to {@code readDeclared} let a {@code BasicInstSet} (which
     * overrides the declared form with its union traversal) re-enter the traversal from its own own-level read, and the
     * stack died. Both forms reach the tables through this, so an override of either cannot do that.
     * <p>
     * {@code measured}: a deliberate read is an access, run through the q-proc pipeline as any space's is (an analq on
     * the set counts and times it). The declared read is the machine's second ask of what memory, where the set is
     * mounted, already asked it, so its q-procs answer their queries but it is no access of its own: a miss is counted
     * once.
     */
    private Obj readTables(final fURI pattern, final boolean measured) {
        if (Objects.equals(this.vid, pattern)) return this;
        // a trailing / reads the arrows below its head, as u/+/ does (Space.Helper.resolveRead)
        if (pattern.isBranch() && !pattern.hasPattern())
            return this.readTables(pattern.asNode().extend("+").asBranch(), measured);
        // dom admission: a contract's dom is admitted for a queried dom iff it lies
        // on the queried type's single path to the root (eg nat -> int -> # admits
        // the int-dom plus, not the real-dom one), or the dom is generic (binds to
        // anything). siblings (metric/imperial under real) admit each other for
        // no query. results are ranked closest-to-the-token first.
        final Type queriedDom = !pattern.hasDom() ? null : T(pattern.dom());
        final Type queriedRng = !pattern.hasRng() ? null : T(pattern.rng());
        // THE Q-PROC PIPELINE IS EVERY SPACE'S (Marko, 2026-12-24): an instset that declares a q-proc runs it as any
        // space does, so an analq on it counts and times each read, the instruction or type it looked up
        final Supplier<Obj> tables = () -> {
            // a branch read keys each arrow by its path below the pattern's head (Space.Helper.rest)
            final fURI head = pattern.isNode() ? null : Space.Helper.head(pattern);
            final Function<fURI, Uri> key = at -> uri(Space.Helper.rest(head, at));
            final fURI userQueries = pattern.hasArgs() ? pattern.polyLess() : pattern;
            final Obj result = objs(admitted(pattern, queriedDom, queriedRng)
                                            // The args qualifier matches the declaration. It never replaces the declaration.
                                            .map(i -> userQueries.hasNonDomRngQ()
                                                    ? i.clone().selfTID(i.tid().copyQ(userQueries))
                                                    : i)
                                            .map(i -> pattern.isNode() ? i : rel(key.apply(i.tid()), i)))
                    .append(readTable(TYPE_TABLE, pattern, key))
                    .append(readTable(REWRITE_TABLE, pattern, key))
                    .append(readTable(CONST_TABLE, pattern, key));
            // A PATH BELOW THE SET WALKS ITS REC (Marko, 2026-11-10): what no table holds is the rec's, so
            // */m/math/cat/rewrite answers what */m/math/cat>>rewrite does. A pattern or a query read is the tables'
            // alone
            final int depth = null == this.vid ? 0 : this.vid.segments().size();
            final List<String> below = pattern.segments();
            final Obj traversed = result.isNoObj()
                    && 0 < depth
                    && !pattern.hasQ()
                    && !pattern.hasPattern()
                    && pattern.hasPrefix(this.vid)
                    && below.size() > depth
                    ? this.at(uri(String.join("/", below.subList(depth, below.size()))))
                    : result;
            return traversed;
        };
        // the layer's own gate tests each declared pattern on every read, a cost an instset read thousands of times a
        // compile does not pay for q-procs that only answer their own queries (docq, decq): the layer is taken where a
        // q-proc handles the read itself (an analq a user attached), and answers as the hooks below where none does
        final Lst qs = this.qs();
        final Obj answer = measured && QProc.Helper.readsQless(qs)
                ? QProc.Layer.read(this, pattern, tables)
                : QProc.Helper.processPreRead(qs, pattern).orElseGet(() -> QProc.Helper.processPostRead(qs, pattern, tables.get()));
        // a measured read the process compiler's instruction memo stands in for is run again on each lookup it answers
        if (measured) Cache.measured(this, pattern, answer);
        return answer;
    }

    /** An operation name selects all its signatures. An explicit bracket selects a contract. */
    private static boolean matchesSignature(final fURI signature, final fURI pattern) {
        return (pattern.hasPoly() ? signature : signature.polyLess()).test(pattern);
    }

    private static Obj readTable(final Map<fURI, ? extends Obj> table, final fURI pattern, final Function<fURI, Uri> key) {
        final fURI node = pattern.asNode();
        final List<Map.Entry<fURI, Obj>> matches = new ArrayList<>();
        // synchronizedMap.forEach holds the table lock. Build rels after releasing it: constructing an obj can resolve a type.
        table.forEach((address, value) -> {
            if (null != address && (value.isObjInst() ? matchesSignature(address, node) : address.test(node)))
                matches.add(Map.entry(address, value));
        });
        return objs(matches.stream().map(match -> pattern.isNode() ? match.getValue() : rel(key.apply(match.getKey()), match.getValue())));
    }

    /**
     * the insts of this set matching the pattern's family, admitted on the
     * dom axis per {@link Type#pathIncludes(Type)}, ranked closest-to-the-token
     * first (a no-dom pattern returns them all, unranked). The rule itself lives on
     * {@link Typer.Helper#admitted} — one implementation, shared with the deduction {@code Law.Helper.declared}
     * reads — and this method supplies only the family, looked up in this set's own index.
     */
    private Stream<Obj> admitted(final fURI pattern, final Type queriedDom, final Type queriedRng) {
        // dom admission is a PATH relation, not a name match: a contract on nat's path
        // (nat -> int -> #) is admitted for a nat query, which is what makes ?dom=nat resolve
        // to the int contract. A dom .test(pattern.dom()) here defeats that -- only exact-name
        // doms survive, so nat admits nothing and imperial admits only itself.
        // A READ BINDS A GENERIC (Marko, 2026-11-29): the question here is "the declaration behind this address",
        // not "which contract does this call run", so a generic declaration binds (the selection path does not)
        return Typer.Helper.admitted(this.family(pattern), pattern, queriedDom, queriedRng, true)
                .map(i -> (Obj) i);
    }

    /**
     * this set's registrations of one family — the table is keyed by the inst's base path, and every key that meets the
     * pattern's either way ({@link fURI#bimatches}, a test, not an equality) answers, so the keys are traversed rather than
     * looked up: a patterned name reads several families at once.
     */
    private Stream<Inst> family(final fURI pattern) {
        final fURI node = pattern.basePath().asNode();
        final List<Inst> matches = new ArrayList<>();
        INST_TABLE.forEach((address, insts) -> {
            if (address.bimatches(node))
                matches.addAll(insts);
        });
        return matches.stream();
    }

    /**
     * private Stream<Obj> admitted(final fURI pattern) {
     * final Stream<Obj> insts = INST_TABLE.entrySet()
     * .stream()
     * .filter(kv -> kv.getKey().test(pattern.basePath().asNode()))
     * .flatMap(kv -> kv.getValue().stream())
     * .<Obj>map(i -> i)
     * .filter(i -> !pattern.hasDom() || Obj.Helper.isRefinementOfTid(pattern.dom(), i.tid().dom(), i.tid().dom()))
     * .filter(i -> !pattern.hasRng() || Obj.Helper.isRefinementOfTid(pattern.rng(), i.tid().rng(), i.tid().rng()));
     * //.filter(i -> !pattern.hasRng() || i.rng().vidOrTid().test(pattern.rng()));
     * return pattern.hasDom() ?
     * insts.sorted(Comparator.comparingInt(i -> T(pattern).pathTo(i.dom()))) : insts;
     * }
     *
     * @param vid
     * @param obj
     * @return
     */
    @Override
    public Obj write(final fURI vid, final Obj obj) {
        // the q-proc pipeline is every space's: its guards judge the write before it is received, and its broadcasts tell of
        // it after (QProc.Layer.write)
        return QProc.Layer.write(this, vid, obj, () -> {
            // EVERY BRANCH BELOW WRITES TO A TABLE, so the version advances here, where the mutation
            // begins, and once more where it ends — a version bumped per branch is a version a new
            // branch can forget.
            this.isaChanged();
            // noobj is the zero inst, so an actual instruction is told by isObjInst: an isInst() here
            // took
            // every noobj write for an instruction, filed noobj in INST_TABLE, and never reached the
            // delete
            if (obj.isObjInst()) {
                final Inst inst = obj.as();
                // AN INSTRUCTION WRITTEN UNDER A REWRITE'S TID IS THAT REWRITE (Marko, 2026-11-10): a
                // rewrite's identity is its tid, so what is written there replaces it here, or shadows
                // what this set imports, as any re-declared identity does (its inactive shadow, or the
                // rewrite itself). A code dom alone makes no rewrite: code's own operations are insts
                if (this.rewrites().stream()
                        .anyMatch(rewrite -> rewrite.tid().equals(inst.tid()))) {
                    REWRITE_TABLE.put(inst.tid(), inst);
                } else {
                    Machine.current().instset().registerRedirect(f(vid.name()), vid);
                    this.addInstruction(inst);
                }
            } else if (obj.isType()) {
                TYPE_TABLE.put(vid, obj.as());
            } else if (obj.isNoObj()) {
                // A NOOBJ WRITE IS A DELETE: every instruction at the address goes, and every rewrite,
                // which is keyed by its tid (Marko, 2026-11-10: a rewrite is switched off and on in the
                // pool). An address that holds no instruction holds none to remove. A write the q-procs
                // speak (?decq resets a declaration with noobj) is theirs, and deletes no entry here:
                // the
                // contract's own tid tests that address, so it would delete the instruction it declares
                if (!vid.hasNonDomRngQ()) {
                    // under the table's lock: a registration that replaces swaps the operation's set (addInstruction),
                    // and a delete from the set it swapped out would be lost
                    INST_TABLE.computeIfPresent(vid.basePath(), (operation, insts) -> {
                        insts.removeIf(i -> matchesSignature(i.tid(), vid));
                        return insts;
                    });
                    REWRITE_TABLE.keySet().removeIf(tid -> matchesSignature(tid, vid));
                    // a type or const is keyed by its vid, as a rewrite is by its tid, so a
                    // noobj at that vid clears it too — without this, deleting a type an
                    // instruction set declared left its table entry behind and every read
                    // answered it again
                    final boolean cleared = TYPE_TABLE.entrySet().removeIf(entry ->
                            entry.getKey().test(vid)
                                    || (null != entry.getValue().vid() && entry.getValue().vid().test(vid)))
                            || CONST_TABLE.entrySet().removeIf(entry ->
                                    entry.getKey().test(vid)
                                            || (null != entry.getValue().vid()
                                                    && entry.getValue().vid().test(vid)));
                    // A COPY IN A DATA SPACE BELOW RESURFACES — only when a type or const was
                    // actually cleared: a type's auto-register writes it through memory before its
                    // instruction set mounts, so it sits in a data space too, and the union's read
                    // falls through to that copy when this set answers noobj. An instruction-only
                    // delete clears no such entry and reaches no data space. The delete goes through
                    // each memory level's through() (its q-procs), never a bare space write, and a
                    // refused delete answers as a fail instead of silently leaving the copy
                    if (cleared) {
                        final List<Obj> failed = new ArrayList<>();
                        for (Memory memory = Machine.current().memory(); null != memory;
                                memory = memory.previous())
                            for (final Space space : Memory.spaces(memory.spaces()))
                                if (!(space instanceof InstSet) && vid.test(space.pattern())) {
                                    final Obj propagated = memory.through(space, vid, obj);
                                    if (propagated.isFail()) failed.add(propagated);
                                }
                        if (!failed.isEmpty()) {
                            this.isaChanged();
                            return objs(failed.toArray(new Obj[0]));
                        }
                    }
                }
            } else if (!Objects.isNull(vid)) {
                CONST_TABLE.put(vid, obj);
                // throw MTronException.of("inst set %s can only store insts, types, and rewrites:
                // {{r}}!{{/r}} %s", this.simpeToString(), obj);
            }
            // ... and once more where it ends: a view a reader memoized while the table changed was
            // recorded with the first bump, so this one retakes it
            this.isaChanged();
            return obj;
        });
    }

    public Set<Sugar> sugars() {
        return Set.of();
    }
}
