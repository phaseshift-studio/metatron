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

package studio.phaseshift.metatron.isa.m.web.space;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.QCollection;
import studio.phaseshift.metatron.isa.Space;
import studio.phaseshift.metatron.isa.m.mach.type.Machine;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.Analyzer;
import studio.phaseshift.metatron.isa.m.mach.type.analyzer.BasicAnalyzer;
import studio.phaseshift.metatron.isa.m.space.memSpace;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.MTronException;

import static studio.phaseshift.metatron.Tokens.*;
import static studio.phaseshift.metatron.furi.fURI.Singleton.f;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MInst.instLambda;
import static studio.phaseshift.metatron.isa.m.type.impl.MLst.lst;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.PORTAL_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mintShortUUID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/** A portal's shared definitions and the session records served through its websocket route. */
public final class PortalSpace extends memSpace {
    public interface Client {
        void changed();

        void close();
    }

    private boolean closed;
    private final Set<String> rendererRevisions = ConcurrentHashMap.newKeySet();
    private final Analyzer analyzer = new BasicAnalyzer("portal");
    private final Map<fURI, Client> sessions = new ConcurrentHashMap<>();

    private record Subscription(fURI source, fURI id) {}
    private final Map<fURI, Subscription> subscriptions = new ConcurrentHashMap<>();

    private PortalSpace(final Rec config) {
        super(mutableMap(config.jvm()), PORTAL_TID, config.vid());
        this.jvm().put(uri(ANALYZER), this.analyzer);
    }

    public static PortalSpace of(final Rec config) {
        return Space.Helper.construct(() -> new PortalSpace(config));
    }

    public fURI connect(final fURI request, final Client connection) {
        final Rec catalog = rec("renderer", this.pinRenderers());
        final Obj library = this.at("library");
        if (library.isRec()) catalog.jvm().put(uri("library"), this.pin(library.asRec()));
        this.rendererRevisions.add(rendererRevision(catalog));
        final Obj initial;
        if (request.hasQ("snapshot")) {
            final String name = request.q("snapshot");
            if (!name.matches("[A-Za-z0-9_-]+")) throw MTronException.of("invalid snapshot name: %s", name);
            final Obj saved = copy(this.read(this.pattern().retract(1).extend("snapshot").extend(name)));
            if (!saved.isRec() || !saved.asRec().atDirect("page").isRec()
                    || !this.rendererRevisions.contains(rendererRevision(saved.asRec())))
                throw MTronException.of("invalid portal snapshot or unknown renderer revision: %s", name);
            initial = saved;
        } else {
            catalog.jvm().put(uri(CARD), rec());
            final Obj page = this.at(DEFAULT_PAGE);
            if (page.isUri()) {
                final Obj layout = Machine.read(page.uriValue());
                if (layout.isRec()) catalog.jvm().put(uri("page"), copy(layout));
                // WHERE THE PAGE CAME FROM: the portal saves a page where its person chooses, and this is the address
                // it offers, so the browser never guesses a page's address from a scheme
                catalog.jvm().put(uri(DEFAULT_PAGE), page);
            }
            initial = catalog;
        }
        synchronized (this.sessions) {
            if (this.closed) throw MTronException.of("portal is closed");
            final fURI address = mintShortUUID(this.pattern().retract(1).extend(SESSION), true, false, 5);
            super.write(address, initial);
            this.sessions.put(address, connection);
            try {
                this.bindCards(address);
                Analyzer.Helper.set(this.analyzer, f("sessions"), this.sessions.size());
            } catch (final RuntimeException e) {
                this.disconnect(address, connection);
                throw e;
            }
            return address;
        }
    }

    private static Obj copy(final Obj value) {
        return ObjmtronSerializer.parse(ObjmtronSerializer.single().write(Space.Helper.strip(value)));
    }

    private static String rendererRevision(final Rec state) {
        final Rec revision = rec("renderer", state.<Obj>atDirect("renderer"), "library", state.<Obj>atDirect("library"));
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(ObjmtronSerializer.single().outputBytes(revision));
            return HexFormat.of().formatHex(digest.digest());
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private Rec pinRenderers() {
        final Rec definitions = rec();
        final Obj catalog = this.read(this.pattern().retract(1).extend("card"));
        if (catalog.isRec()) this.pinDefinitions(catalog.asRec(), null, definitions);
        return definitions;
    }

    // A boot can declare a full tid as one rec key. Console writes to card/m/demo/count
    // can also lay out that tid as nested records. Both forms register the same renderer.
    private void pinDefinitions(final Rec tree, final fURI prefix, final Rec definitions) {
        tree.elements().forEach(entry -> {
            if (!entry.second().isRec()) return;
            final fURI key = entry.first().uriValue();
            final fURI tid = null == prefix ? key : prefix.extend(key);
            final Rec fields = entry.second().asRec();
            final Rec pinned = this.pin(fields);
            if (!pinned.isEmpty()) definitions.jvm().put(uri(tid), pinned);
            if (fields.elements().anyMatch(child -> child.second().isRec()))
                this.pinDefinitions(fields, tid.isAbsolute() ? tid : f("/").extend(tid), definitions);
        });
    }

    private Rec pin(final Rec implementations) {
        final Map<Obj, Obj> renderers = new LinkedHashMap<>();
        implementations.elements().filter(renderer -> renderer.second().isUri()).forEach(renderer -> {
            final Obj source = Machine.read(renderer.second().uriValue());
            if (!source.isNoObj() && !source.isFail()) renderers.put(renderer.first(), Space.Helper.strip(source));
        });
        return rec(renderers);
    }

    public void disconnect(final fURI address, final Client client) {
        synchronized (this.sessions) {
            if (this.sessions.remove(address, client)) {
                this.removeSubscriptions(address);
                super.write(address, noobj());
                Analyzer.Helper.set(this.analyzer, f("sessions"), this.sessions.size());
            }
        }
    }

    @Override
    public void close() {
        synchronized (this.sessions) {
            if (this.closed) return;
            this.closed = true;
            this.sessions.forEach((address, client) -> {
                this.disconnect(address, client);
                client.close();
            });
        }
        super.close();
    }

    private void removeSubscriptions(final fURI root) {
        this.subscriptions.entrySet().removeIf(entry -> {
            if (!entry.getKey().hasPrefix(root)) return false;
            final Subscription sub = entry.getValue();
            Machine.write(sub.source().q(SUBQ, sub.id().toString()), noobj());
            return true;
        });
    }

    /**
     * THE CARDS OF A LAYOUT BY THEIR IDS (Marko, 2026-12-16): a card, a leaf or a group, carries an id, a uri the
     * session minted, and its record is card/&lt;id&gt;. The layout comes back as a copy in which every card is a rec of
     * its own; a card with no id, or with one an earlier card took, is left to {@code unassigned}.
     */
    private static Obj collect(final Obj layout, final Map<String, Rec> cards, final List<Rec> unassigned) {
        if (!layout.isLst()) return layout;
        final List<Obj> items = new ArrayList<>();
        for (final Obj item : layout.lstValue()) {
            if (!item.isRec()) {
                items.add(item);
                continue;
            }
            final Rec card = rec(mutableMap(item.asRec().jvm()), item.tid(), null);
            items.add(card);
            final Obj children = card.atDirect(CARD);
            if (children.isLst()) card.jvm().put(uri(CARD), collect(children, cards, unassigned));
            final Obj id = card.atDirect(ID);
            if (!id.isUri() || null != cards.putIfAbsent(id.uriValue().toString(), card)) unassigned.add(card);
        }
        return lst(items, layout.tid(), null);
    }

    private void bindCards(final fURI root) {
        final Map<String, Rec> cards = new LinkedHashMap<>();
        final List<Rec> unassigned = new ArrayList<>();
        final fURI cardRoot = root.extend(CARD);
        final fURI layoutAddress = root.extend("page").extend(LAYOUT);
        final Obj layout = collect(super.read(layoutAddress), cards, unassigned);
        // A CARD WITHOUT AN ID IS GIVEN ONE, a short uuid no record and no other card of the layout holds, written back
        // into the session's page, so the page binds each card to its record by the id it reads there. A saved page
        // keeps its ids (Marko, 2026-12-16: "keep the ids")
        for (final Rec card : unassigned) {
            fURI id;
            do id = mintShortUUID(cardRoot, true, false, 5); while (cards.containsKey(id.name()));
            card.jvm().put(uri(ID), uri(id.name()));
            cards.put(id.name(), card);
        }
        if (!unassigned.isEmpty()) super.write(layoutAddress, layout);
        final Obj previous = super.read(cardRoot);
        if (previous.isRec()) previous.asRec().elements().forEach(entry -> {
            final String key = entry.first().uriValue().toString();
            if (!cards.containsKey(key)) {
                this.removeSubscriptions(cardRoot.extend(key));
                super.write(cardRoot.extend(key), noobj());
            }
        });
        cards.forEach((key, item) -> {
            final fURI address = cardRoot.extend(key);
            final Obj held = super.read(address);
            final Rec card = rec(mutableMap(item.jvm()), item.tid(), null);
            if (held.isRec()) held.asRec().jvm().forEach(card.jvm()::putIfAbsent);
            super.write(address, card);
            final Obj at = item.atDirect(VID);
            if (!at.isUri()) return;
            final fURI vid = at.uriValue();
            if (!vid.hasQ(SUBQ) || this.subscriptions.containsKey(address)) return;
            final fURI source = vid.removeQ(SUBQ);
            if (!QCollection.subscribable(source)) return;
            final Subscription sub = new Subscription(source, f("portal_" + UUID.randomUUID().toString().replace("-", "")));
            this.subscriptions.put(address, sub);
            final Obj callback = instLambda((pub, inst) -> {
                final Client client;
                final Obj result;
                synchronized (this.sessions) {
                    if (this.subscriptions.get(address) != sub) return noobj();
                    final fURI origin = pub.lstValue().getFirst().uriValue();
                    // A subscription card stores the publication itself. Do not forward that delivery again.
                    if (origin.hasPrefix(root.retract(1)) && origin.segmentLength() == address.segmentLength() + 1
                            && origin.retract(2).name().equals(CARD) && origin.name().equals(VALUE)
                            && QCollection.SUBQ_PUB_TID.equals(pub.lstValue().getLast().tid().basePath())) return noobj();
                    client = this.sessions.get(root);
                    result = super.write(address.extend(VALUE), pub);
                }
                if (!result.isFail()) client.changed();
                return result;
            });
            final Obj registered = Machine.write(source.addQ(SUBQ),
                    rec(mutableMap(uri(CODE), callback), QCollection.SUBQ_SUB_TID, sub.id()));
            if (registered.isFail() || registered.isNoObj()) this.subscriptions.remove(address, sub);
        });
    }

    @Override
    public Obj read(final fURI address) {
        if (address.hasPrefix(this.pattern().retract(1).extend(SESSION))) return super.read(address);
        final fURI target = Space.Helper.routeFromSpace(address, this.routes());
        return target.equals(address) ? super.read(address) : Machine.read(target);
    }

    @Override
    public Obj write(final fURI address, final Obj value) {
        final fURI sessionsRoot = this.pattern().retract(1).extend(SESSION);
        if (!address.hasPrefix(sessionsRoot)) {
            final fURI target = Space.Helper.routeFromSpace(address, this.routes());
            final Obj stored = address.hasPrefix(this.pattern().retract(1).extend("snapshot")) && value.isRec()
                    ? copy(value) : value;
            return target.equals(address) ? super.write(address, stored) : Machine.write(target, stored);
        }
        final fURI root = address.head(sessionsRoot.segmentLength() + 1);
        final Client client;
        final Obj result;
        synchronized (this.sessions) {
            client = this.sessions.get(root);
            if (null == client) throw MTronException.of("unknown portal session: %s", root);
            if (address.hasPattern() || address.hasPrefix(root.extend("renderer")) || address.hasPrefix(root.extend("library")))
                throw MTronException.of("session renderers are pinned when the session opens");
            if (address.qLess().equals(root)) {
                if (!value.isRec()) throw MTronException.of("a portal session is a record");
                final Obj pinned = super.read(root.extend("renderer"));
                if (!pinned.equals(value.asRec().at("renderer")) || !super.read(root.extend("library")).equals(value.asRec().at("library")))
                    throw MTronException.of("snapshot renderer revisions differ from this session");
            }
            result = super.write(address, value);
            if (!result.isFail() && (address.equals(root) || address.hasPrefix(root.extend("page"))))
                this.bindCards(root);
        }
        if (!result.isFail()) client.changed();
        return result;
    }
}
