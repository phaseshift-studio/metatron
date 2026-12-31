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

package studio.phaseshift.metatron.isa.m.db.tble.space;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.AbstractInstSet;
import studio.phaseshift.metatron.isa.m.db.tble.tbleSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static studio.phaseshift.metatron.Tokens.INSTSET_TID;
import static studio.phaseshift.metatron.Tokens.PATTERN;
import static studio.phaseshift.metatron.furi.fURI.Singleton.ALL;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * A TABLE SPACE'S SCHEMA IS ITS DATABASE'S CATALOG (Marko, 2026-12-27: "the instset is backed by catalog and now the two
 * are always in sync"; 2026-12-31: "Database catalog as instset backend"): an instruction set whose types are the tables
 * the catalog lists, each read from the catalog when a read names it ({@link tbleSpace#catalogType}), so a table a write
 * makes or alters, or another client's DDL, is the type the next read returns, and nothing is copied out of the catalog
 * to fall out of step with it. Its table holds what the last read found, which the inherited reads answer from. A table
 * space that names no schema names this one ({@code /tble/acme} for a space at {@code acme:#}), and the space's schema
 * route reads it there ({@code acme:schema/customers}, SchemaSpace.Helper.mount), as a graph's reads /tp3/modern.
 * <p>
 * IT TAKES NO WRITE: a table's type is its columns, made and altered by the DDL the space runs (the rows written to its
 * tables, its sql instruction), so a write to the schema is refused.
 *
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class tbleCatalog extends AbstractInstSet {

    private final tbleSpace space;

    public tbleCatalog(final tbleSpace space, final fURI vid) {
        super(mutableMap(uri(PATTERN), uri(vid.extend(ALL))), INSTSET_TID, vid);
        this.space = space;
    }

    @Override
    public Obj read(final fURI pattern) {
        this.refresh(pattern);
        return super.read(pattern);
    }

    @Override
    public Obj readDeclared(final fURI pattern) {
        this.refresh(pattern);
        return super.readDeclared(pattern);
    }

    /**
     * Every table's type, as the catalog states it now; what the set last read once the space has closed.
     */
    @Override
    public Set<Type> types() {
        if (this.space.isOpen())
            this.refreshAll();
        return super.types();
    }

    /**
     * THE TABLES A READ NAMES, read from the catalog: the one a literal address below the schema names, and every table
     * the catalog lists for a pattern there; nothing for the schema itself, an address outside it, or a space that has
     * closed.
     */
    private void refresh(final fURI pattern) {
        if (null == pattern || !this.space.isOpen() || !pattern.hasPrefix(this.vid()))
            return;
        final List<String> segments = pattern.segments();
        final int depth = this.vid().segmentLength();
        if (segments.size() <= depth) {
            // a trailing / reads every table's arrow (AbstractInstSet: u/ is u/+/)
            if (pattern.isBranch())
                this.refreshAll();
            return;
        }
        final String table = segments.get(depth);
        if (pattern.head(depth + 1).hasPattern())
            this.refreshAll();
        else
            this.refresh(table);
    }

    /**
     * THE CATALOG'S TABLES, EACH READ AGAIN, and a table the catalog no longer lists gone from the set.
     */
    public void refreshAll() {
        final List<String> tables = this.space.collections().toList();
        List.copyOf(this.TYPE_TABLE.keySet()).stream()
                .filter(vid -> vid.segmentLength() == this.vid().segmentLength() + 1 && !tables.contains(vid.name()))
                .forEach(this::forget);
        tables.forEach(this::refresh);
    }

    /**
     * A TABLE'S TYPE, READ FROM THE CATALOG: a type that states what the set held states nothing new, and one that
     * differs, or a table the catalog no longer holds, is a change of the set, so a name resolved to the table's type is
     * resolved again (the type graph) and a compile that read the set is retaken (its version).
     */
    public Type refresh(final String table) {
        return this.refresh(table.toLowerCase(), false, new HashSet<>());
    }

    /**
     * A KEY IS TYPED BY THE TABLE IT POINTS AT, by name (ExistingTableSchema.referenceType), a name resolved to the type
     * held when the key's own table was read: a table whose type changed has the tables with a key into it read again,
     * each once, so none keeps the type it replaced.
     */
    private Type refresh(final String table, final boolean again, final Set<String> read) {
        final Type type = this.space.catalogType(table);
        final fURI vid = this.vid().extend(table);
        if (null == type) {
            this.forget(vid);
            return null;
        }
        final Type held = this.TYPE_TABLE.get(vid);
        if (!again && null != held && held.tid().equals(type.tid()) && Objects.equals(held.isPredicateObj(), type.isPredicateObj()))
            return held;
        this.TYPE_TABLE.put(vid, type);
        this.changed(vid);
        if (read.add(table))
            this.space.existingTableSchema().referencing(table).forEach(other -> this.refresh(other, true, read));
        return type;
    }

    /**
     * The type the set read for a table last, null for none.
     */
    public Type type(final String table) {
        return this.TYPE_TABLE.get(this.vid().extend(table.toLowerCase()));
    }

    private void forget(final fURI vid) {
        if (null != this.TYPE_TABLE.remove(vid))
            this.changed(vid);
    }

    private void changed(final fURI vid) {
        this.isaChanged();
        if (Machine.loaded())
            Machine.current().memory().typeGraph().onWrite(vid);
    }

    /**
     * A WRITE IS REFUSED: the schema is the catalog, which the DDL the space runs makes and alters.
     */
    @Override
    public Obj write(final fURI vid, final Obj obj) {
        return fail("%s is the schema of %s, its database's catalog: a table's type is its columns, made and altered by the rows the space writes and the sql it runs, and the schema takes no write",
                vid, this.space.vid());
    }
}
