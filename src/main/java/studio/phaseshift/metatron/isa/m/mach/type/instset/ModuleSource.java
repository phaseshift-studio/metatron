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

package studio.phaseshift.metatron.isa.m.mach.type.instset;

import static studio.phaseshift.metatron.Tokens.ICON;
import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.Tokens.INSTSET_TID;
import static studio.phaseshift.metatron.Tokens.PREFIX;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.furi.q.QCollection.MIMEQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.parser.mParser;
import studio.phaseshift.metatron.isa.m.type.InstSet;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.MIME;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

/**
 * Module source is read as text from its address and loaded in the caller's machine.
 */
public record ModuleSource(fURI address, String source, Rec metadata) {

    public static boolean isModule(final fURI address) {
        return address.name().endsWith(".instset.mtron");
    }

    public static ModuleSource read(final fURI address) {
        if (!isModule(address) || address.hasPattern() || address.hasBranches())
            throw MTronException.of("expected one .instset.mtron module address: %s", address);
        final fURI file = sourceAddress(address);
        final Obj bytes = Machine.read(asBytes(file));
        if (!bytes.isBytes()) throw MTronException.of("unable to read module source at %s: %s", address, bytes);
        return parseSource(file, new String(bytes.asBytes().jvm().array(), StandardCharsets.UTF_8));
    }

    static Rec readInstSet(final fURI root) {
        if (root.hasPattern() || root.hasBranches()) throw MTronException.of("expected one module address: %s", root);
        final fURI address = root.extend(INSTSET);
        final Obj value = Machine.read(address);
        // A wire reply carries the declaration as a typed record with its original vid.
        if (!value.isRec() || !INSTSET_TID.equals(value.tid().basePath()) || null == value.vid())
            throw MTronException.of("expected an addressed instruction set at %s: %s", address, value);
        return value.asRec();
    }

    /**
     * Read the installer of a module being called directly as an mtron source file.
     */
    public static Obj readInstaller(final fURI address, final String source) {
        return parseSource(address, source).installer();
    }

    private static ModuleSource parseSource(final fURI address, final String source) {
        final var parsed = mParser.m_source_header().parse(source);
        if (parsed.isFailure())
            throw MTronException.of("invalid source header at %s (offset %d): %s", address, parsed.getPosition(),
                    parsed.getMessage());
        final mParser.SourceHeader header = parsed.get();
        final Rec metadata = header.metadata();
        final Obj instset = metadata.atDirect(uri(INSTSET));
        if (!instset.isNoObj() &&
                (!instset.isUri() || !instset.uriValue().isAbsolute() || instset.uriValue().hasPattern() ||
                        instset.uriValue().hasBranches()))
            throw MTronException.of("module metadata at %s must name one absolute instruction set: %s", address,
                    instset);
        final Obj prefix = metadata.atDirect(uri(PREFIX));
        if (!prefix.isNoObj() && (instset.isNoObj() || !prefix.isUri() ||
                !prefix.uriValue().toString().matches("[a-zA-Z][a-zA-Z0-9+.-]*"))) throw MTronException.of(
                "module metadata at %s requires a scheme name and an instruction set for prefix: %s", address, prefix);
        final Obj icon = metadata.atDirect(uri(ICON));
        if (!icon.isNoObj() && (!icon.isUri() || !icon.uriValue().toString().matches("[a-zA-Z0-9_-]+[.]svg")))
            throw MTronException.of("expected a module-local SVG filename for icon at %s", address);
        return new ModuleSource(address, header.body(), metadata);
    }

    public static fURI asBytes(final fURI address) {
        return address.q(MIMEQ_PATTERN.toString(), MIME.MIMEType.APPLICATION_OCTET_STREAM.value);
    }

    static fURI sourceAddress(final fURI address) {
        // A namespace prefix on the peer's first path component names one of its spaces, so the address is the peer's
        // relative uri (//0:::fixture:mtrx, ruling 23), which the peer reads as its spaces bind the prefix: the path
        // without its root, hanging from the peer's root machine, every other part of the address kept.
        final List<String> path = address.path();
        if (address.hasHost() && path.size() > 1 && path.getFirst().isEmpty() && !path.get(1).isEmpty() &&
                path.get(1).indexOf(':') > 0 && f(path.get(1)).hasScheme())
            return fURI.of(address.s(), address.scheme(), address.host(), address.port(), List.of(""),
                           path.subList(1, path.size()), address.p(), address.poly(), address.qMap(), address.templates());
        return address;
    }

    // An empty directory and an absent path both read as noobj. With a representation query
    // fsSpace returns the directory's address, whereas mimeq encodes the absent value as null.
    static boolean missingDirectory(final fURI address) {
        final Obj value = Machine.read(asBytes(address));
        if (value.isFail()) throw value.asFail().asException();
        return value.isNoObj() || (value.isBytes()
                && "null".equals(new String(value.asBytes().jvm().array(), StandardCharsets.UTF_8)));
    }

    static Stream<fURI> files(final fURI directory, final Obj tree) {
        if (tree.isFail()) throw MTronException.of("unable to list files at %s: %s", directory, tree);
        if (!tree.isRec()) return Stream.empty();
        return tree.asRec().jvm().entrySet().stream()
                .filter(entry -> entry.getKey().isUri())
                .flatMap(entry -> {
                    final fURI child = directory.extend(entry.getKey().uriValue());
                    return entry.getValue().isRec() ? files(child, entry.getValue()) : Stream.of(child);
                });
    }

    public InstSet load() {
        return inFrame(this::mount);
    }

    static <T> T inFrame(final Supplier<T> body) {
        final Machine frame = Machine.current().push();
        try {
            return Machine.Helper.evalAt(frame, body);
        } finally {
            frame.pop();
        }
    }

    private Obj installer() {
        final Obj prefix = this.metadata.atDirect(uri(PREFIX));
        return prefix.isNoObj() ? ObjmtronSerializer.single().read(this.source) :
                mParser.withSourcePrefix(prefix.uriValue().toString(), this.metadata.atDirect(uri(INSTSET)).uriValue(),
                        () -> ObjmtronSerializer.single().read(this.source));
    }

    InstSet mount() {
        final Machine frame = Machine.current();
        final List<InstSet> before = frame.instset().members();
        final Obj result = Machine.Helper.evalAt(frame, () -> {
            final Obj installer = this.installer();
            return installer.isObjCall() ?
                    installer.apply(installer.asCall().dom().c().isZero() ? noobj() : uri(this.address)) : installer;
        });
        final Obj failure = result.stream().filter(Obj::isFail).findFirst().orElse(null);
        if (null != failure) throw MTronException.of("unable to load module %s: %s", this.address, failure);
        final List<InstSet> mounted = frame.instset().members().stream()
                .filter(set -> null != set.vid() && before.stream().noneMatch(old -> old == set)).toList();
        if (mounted.size() != 1)
            throw MTronException.of("module %s must declare one instruction set, found %s", this.address,
                    mounted.stream().map(InstSet::vid).toList());
        final InstSet isa = mounted.getFirst();
        final Obj declared = this.metadata.atDirect(uri(INSTSET));
        if (!declared.isNoObj() && !isa.vid().equals(declared.uriValue()))
            throw MTronException.of("module %s names %s in its metadata but declares %s", this.address, declared,
                    isa.vid());
        return isa;
    }
}
