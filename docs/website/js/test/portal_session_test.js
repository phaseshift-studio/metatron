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
import {notification} from "../app/portal-session.js";
import {fromJSON, noobj} from "../sdk/mtron-obj.js";
import {parse} from "../sdk/obj_mtron_serializer.js";
import {sharedRows} from "./shared_rows.js";

test("only the session write invalidates the displayed snapshot", () => {
    assert.deepEqual(notification(parse("reply(start(true).to(</session>),<0x1234>)")),
        {changed:true, answer:"true@<0x1234>"});
    assert.equal(notification(parse("reply(start(true).to(</other>),<0x1234>)")).changed, false);
    assert.equal(notification(parse("reply(start(true).to(</session>),</other>)")), null);
    assert.equal(notification(parse("42")), null);
});
test("the notification names a start's boolean and only a hex tag", () => {
    assert.deepEqual(notification(parse("reply(start(false).to(</session>),<0xab>)")),
        {changed:false, answer:"false@<0xab>"});
    assert.equal(notification(parse("reply(start(false).to(</session>),<0xab>)")).changed, false);
    assert.equal(notification(parse("reply(start(true),<0xab>)")).changed, false,
        "a reply whose steps are not start then to has not changed the session");
    assert.equal(notification(parse("reply(start(true).to(</session>),<0xnot-hex>)")), null);
    assert.equal(notification(parse("other(start(true).to(</session>),<0xab>)")), null,
        "only a reply notification changes the session");
});
test("the notification the machine sends in x-mtron+json is read as one", () => {
    /* the machine's own json of the notification, a row of src/test/resources/lossless_json/rows.csv */
    const [, json] = sharedRows("lossless_json/rows.csv").find(([spelling]) => spelling.startsWith("/m/mach/inst/reply("));
    assert.deepEqual(notification(fromJSON(JSON.parse(json))), {changed: true, answer: "true@<0xab>"});
    assert.equal(notification(noobj), null, "a frame that is no json, read as no obj, is no notification");
});
