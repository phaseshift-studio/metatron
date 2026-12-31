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
import studio.phaseshift.metatron.isa.SchemaSpace;
import studio.phaseshift.metatron.isa.m.db.tble.tbleSpace;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Type;

import java.util.ArrayList;
import java.util.List;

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
 * to fall out of step with it. Its table holds what the last read found, which the inherited reads return. A table space
 * that names no schema names this one ({@code /tble/acme} for a space at {@code acme:#}), and the space's schema route
 * reads it there ({@code acme:schema/customers}, SchemaSpace.Helper.mount), as a graph's reads /tp3/modern. A mount
 * reads none of it: a table is read when a read names it, as the space's discovery is lazy.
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

    /**
     * A ROUTED READ, the deliberate one: the tables it names are read from the catalog first. The fallback read
     * ({@link #readDeclared}) is the inherited one, which returns what the set holds and reads no catalog.
     */
    @Override
    public Obj read(final fURI pattern) {
        this.refresh(pattern);
        return super.read(pattern);
    }

    /**
     * THE TABLES A READ NAMES, read from the catalog: the one a literal address below the schema names, and every table
     * the catalog lists for a pattern there or a branch read of the schema ({@code acme:schema/+},
     * {@code acme:schema/}); nothing for the schema itself, an address outside it, or a space that has closed.
     */
    private void refresh(final fURI pattern) {
        if (null == pattern || !pattern.hasPrefix(this.vid()) || !this.space.isOpen())
            return;
        final List<String> segments = pattern.segments();
        final int depth = this.vid().segmentLength();
        if (segments.size() <= depth) {
            // a trailing / reads every table's relation (AbstractInstSet: u/ is u/+/)
            if (pattern.isBranch())
                this.refreshAll();
            return;
        }
        if (pattern.head(depth + 1).hasPattern())
            this.refreshAll();
        else
            this.refresh(segments.get(depth));
    }

    /**
     * THE CATALOG'S TABLES, EACH READ AGAIN, and a table the catalog no longer lists gone from the set; the tables it
     * lists, by their names in the set.
     */
    public synchronized List<String> refreshAll() {
        final List<String> tables = this.space.collections().toList();
        this.held().stream().filter(vid -> !tables.contains(vid.name())).forEach(this::forget);
        tables.forEach(table -> this.refresh(table, tables));
        return tables;
    }

    /**
     * THE TABLES THE SET HOLDS, EACH READ AGAIN, as DDL may have altered or dropped any of them, and one the catalog no
     * longer lists gone from the set: a table the set does not hold is read when a read names it. The held tables the
     * catalog still lists.
     */
    public synchronized List<String> refreshHeld() {
        final List<String> tables = this.space.collections().toList();
        final List<String> held = new ArrayList<>();
        this.held().forEach(vid -> {
            if (tables.contains(vid.name()))
                held.add(vid.name());
            else
                this.forget(vid);
        });
        held.forEach(table -> this.refresh(table, tables));
        return held;
    }

    /**
     * The tables the set holds a type for, by their names in the set.
     */
    public List<String> tables() {
        return this.held().stream().map(fURI::name).toList();
    }

    /**
     * The addresses of the tables' types the set holds, read under the table's lock (synchronizedMap.forEach).
     */
    private List<fURI> held() {
        final List<fURI> held = new ArrayList<>();
        this.TYPE_TABLE.forEach((vid, type) -> {
            if (vid.segmentLength() == this.vid().segmentLength() + 1)
                held.add(vid);
        });
        return held;
    }

    /**
     * A TABLE'S TYPE, READ FROM THE CATALOG: a type that states what the set held states nothing new
     * (SchemaSpace.Helper.states), and one that differs, or a table the catalog no longer holds, is a change of the set,
     * so a name resolved to the table's type is resolved again (the type graph) and a compile that read the set is
     * retaken (its version). One read at a time, so a slower read never stores the older state over a newer one.
     */
    public synchronized Type refresh(final String table) {
        return this.refresh(table.toLowerCase(), this.space.collections().toList());
    }

    private Type refresh(final String table, final List<String> tables) {
        final Type type = this.space.catalogType(table, tables);
        final fURI vid = this.vid().extend(table);
        if (null == type) {
            this.forget(vid);
            return null;
        }
        final Type held = this.TYPE_TABLE.get(vid);
        if (null != held && SchemaSpace.Helper.states(held, type))
            return held;
        this.TYPE_TABLE.put(vid, type);
        this.changed(vid);
        return type;
    }

    /**
     * The type the set read for a table last, null for none.
     */
    public Type type(final String table) {
        return this.TYPE_TABLE.get(this.vid().extend(table.toLowerCase()));
    }

    /**
     * THE SET HOLDS NOTHING when its space closes: the machine keeps an instruction set a member (BasicInstSet.unroute),
     * so a table's type would still be found by its name through a fallback read.
     */
    public synchronized void clear() {
        this.held().forEach(this::forget);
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
