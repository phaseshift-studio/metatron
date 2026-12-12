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
import {test} from "node:test";
import assert from "node:assert/strict";
import {cardKey, notification, useBrowserLayout} from "../app/portal-session.js";

test("card keys distinguish complete source addresses", () => {
    assert.equal(cardKey("dr"), "dr");
    assert.equal(cardKey("/a"), "v_2f61");
    const vids = ["/a", "v_2f61", "a", "/a?subq", "fs:a", "α"];
    assert.equal(new Set(vids.map(cardKey)).size, vids.length);
});
test("only the session write invalidates the displayed snapshot", () => {
    assert.deepEqual(notification("reply(start(true).to(</session>),<0x1234>)"),
        {changed:true, answer:"true@<0x1234>"});
    assert.equal(notification("reply(start(true).to(</other>),<0x1234>)").changed, false);
    assert.equal(notification("reply(start(true).to(</session>),</other>)"), null);
    assert.equal(notification("42"), null);
});

test("new sessions honor the server page, explicit page selections and snapshot restores", () => {
    assert.equal(useBrowserLayout(true, false, null), false);
    assert.equal(useBrowserLayout(false, false, null), true);
    assert.equal(useBrowserLayout(true, true, null), true);
    assert.equal(useBrowserLayout(true, true, "saved"), false);
});
