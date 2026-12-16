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
import assert from "node:assert/strict";
import { openSession } from "../../../docs/website/js/app/portal-session.js";
import { Session, codecUrl } from "../../../docs/website/js/sdk/mtron-session.js";
import { fromJSON } from "../../../docs/website/js/sdk/mtron-obj.js";

const control = new Session(codecUrl(process.argv[2], "application/x-mtron", "application/x-mtron"));
let phase = 0;
let complete, fail;
const done = new Promise((resolve, reject) => { complete = resolve; fail = reject; });
const timer = setTimeout(() => fail(new Error("portal session timed out at phase " + phase)), 15000);
/* a card's record is named by the id its session minted into the page (card/<id>): the id of the card with a vid */
const idOf = (snapshot, vid) => {
    const card = (snapshot.at("page").at("layout").js || []).find((item) => String(item.at("vid").js) === vid);
    return card && card.at("id").isUri() ? String(card.at("id").js) : null;
};
let cardId = null;
const portal = openSession(process.argv[2], expr => control.request(expr), async (snapshot, root) => {
    if (phase === 0) {
        assert.match(root, /^\/portal\/session\/[a-f0-9]{5}$/);
        assert.match(String(snapshot.at("library").at("js").js), /function register\(/);
        assert.match(String(snapshot.at("renderer").at("/m/web/portal_page/hello").at("js").js), /js-card-demo/);
        phase++;
        await control.request("portal_page::[title=>'spec',layout=>[obj_card::[tid=>/m/int,vid=></events/value?subq>]]].to(<" + root + "/page>)");
    } else if (phase === 1 && snapshot.at("page").isRec()) {
        phase++;
        await control.request("42.to(</events/value>)");
    } else if (phase === 2) {
        cardId = idOf(snapshot, "/events/value?subq");
        assert.match(String(cardId), /^[0-9a-f]{5}$/, "the session minted the card an id");
        const pub = snapshot.at("card").at(cardId).at("value");
        if (!pub.isLst()) return;
        assert.equal(pub.js[1].js, 42);
        phase++;
        await control.request("portal_page::[title=>'empty',layout=>[,]].to(<" + root + "/page>)");
    } else if (phase === 3 && snapshot.at("card").at(cardId).isNoObj()) {
        const subscriptions = await control.request("*</events/value?subq>");
        assert.doesNotMatch(subscriptions, /portal_[0-9a-f]{32}/);
        complete();
    }
}, fail, null, (text) => Promise.resolve(fromJSON(JSON.parse(text))));
try {
    await done;
} finally {
    clearTimeout(timer);
    portal.socket.close();
    control.close();
}
