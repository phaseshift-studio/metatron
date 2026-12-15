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
import {readFileSync} from "node:fs";
import {cardKey, decodeFrame, notification} from "../app/portal-session.js";
import {parse} from "../sdk/obj_mtron_serializer.js";

test("card keys distinguish complete source addresses", () => {
    assert.equal(cardKey("dr"), "dr");
    assert.equal(cardKey("/a"), "v_2f61");
    const vids = ["/a", "v_2f61", "a", "/a?subq", "fs:a", "α"];
    assert.equal(new Set(vids.map(cardKey)).size, vids.length);
});
test("only the session write invalidates the displayed snapshot", () => {
    assert.deepEqual(notification(parse("reply(start(true).to(</session>),<0x1234>)")),
        {changed:true, answer:"true@<0x1234>"});
    assert.equal(notification(parse("reply(start(true).to(</other>),<0x1234>)")).changed, false);
    assert.equal(notification(parse("reply(start(true).to(</session>),</other>)")), null);
    assert.equal(notification(parse("42")), null);
});
test("the notification the machine sends in x-mtron+json is read as one", () => {
    /* the machine's own json of the notification, a row of src/test/resources/lossless_json/rows.csv */
    const rows = readFileSync(new URL("../../../../src/test/resources/lossless_json/rows.csv", import.meta.url), "utf8");
    const row = rows.split("\n").find((line) => line.startsWith("/m/mach/inst/reply("));
    assert.deepEqual(notification(decodeFrame(row.slice(row.indexOf(" % ") + 3))), {changed: true, answer: "true@<0xab>"});
    assert.equal(notification(decodeFrame("not json")), null, "a frame that is no json is no notification");
});
