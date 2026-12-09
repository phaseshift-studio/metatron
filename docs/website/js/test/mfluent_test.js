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
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { f } from '../sdk/furi.js';
import { parse, write } from '../sdk/obj_mtron_serializer.js';
import { mFluent, StartLess } from '../sdk/mfluent.js';

const { from_, move_, start_, inst_, repeat_, auto_, cut_, count_ } = StartLess;

/* what the machine reads back, written again: the writer and the reader agree on a built chain */
const idem = (chain) => assert.equal(write(parse(write(chain))), write(chain), write(chain));

test('mfluent — a read is the from instruction, written as the sugar the console reads', () => {
    assert.equal(write(from_(f('~::instset/sugar'))), '*~::instset/sugar');
    assert.equal(write(from_(f('/phaseshift/clstr/type'))), '*/phaseshift/clstr/type');
    idem(from_(f('~::instset/sugar')));
});

test('mfluent — a location a transport leads is bracketed: bare, ws://h::net reads the local ::net', () => {
    assert.equal(write(from_(f('ws://localhost:1112::net/topology'))), '*<ws://localhost:1112::net/topology>');
    /* a location from its anchor reads bare */
    assert.equal(write(from_(f('//1::net/topology'))), '*//1::net/topology');
    idem(from_(f('ws://localhost:1112::net/topology')));
});

test('mfluent — each step appends the instruction Java\'s fluent appends under its name', () => {
    const chain = move_(f('::a::b::')).from_(f('~::net/topology')).count_();
    assert.deepEqual(chain.insts().map((i) => i.name().toString()), ['/m/mach/inst/move', '/m/inst/from', '/m/inst/count']);
    assert.equal(write(chain), '/m/mach/inst/move(::a::b::).*~::net/topology./m/inst/count()');
    assert.ok(chain instanceof mFluent && chain.isCode());
    idem(chain);
    /* every core name starts a chain at /m/inst, and the machine's at /m/mach/inst */
    assert.equal(StartLess.plus_(1).insts()[0].name().toString(), '/m/inst/plus');
    assert.equal(StartLess.auto_from_(f('/a')).insts()[0].name().toString(), '/m/inst/auto_from');
    assert.equal(cut_(f('//0::a::'), start_(0)).insts()[0].name().toString(), '/m/mach/inst/cut');
    /* retired in Java, absent here */
    assert.equal(StartLess.lift_, undefined);
    assert.equal(StartLess.close_, undefined);
});

test('mfluent — a step never extends the chain it continues: a shared prefix stays what it was', () => {
    const base = start_(1);
    const plus = base.plus_(2);
    const mult = base.mult_(3);
    assert.equal(write(base), '/m/inst/start(1)');
    assert.equal(write(plus), '/m/inst/start(1)./m/inst/plus(2)');
    assert.equal(write(mult), '/m/inst/start(1)./m/inst/mult(3)');
    assert.equal(write(plus.dom(f('int'))), '/m/inst/start(1)./m/inst/plus?<=int(2)');
    assert.equal(write(plus), '/m/inst/start(1)./m/inst/plus(2)', 'retyping answers a new chain');
});

test('mfluent — a JS value stands for its obj: a string is a str, never a uri', () => {
    assert.equal(write(start_('ws').eq_('mcp')), "/m/inst/start('ws')./m/inst/eq('mcp')");
    assert.equal(write(start_([1, 2.5, true, f('/a')])), '/m/inst/start([1,2.5,true,/a])');
    assert.throws(() => start_({a: 1}), /no obj stands for/);
    idem(start_([1, 2.5, true, f('/a')]));
});

test('mfluent — the last instruction takes its typing and query, as Java\'s dom/rng/q set them', () => {
    assert.equal(write(start_(1).plus_(2).dom(f('int')).rng(f('int'))), '/m/inst/start(1)./m/inst/plus?int<=int(2)');
    assert.equal(write(start_(1).plus_(2).q('timeout', '10')), '/m/inst/start(1)./m/inst/plus?timeout=10(2)');
    /* only the last instruction is retyped */
    assert.equal(write(start_(1).plus_(2).dom(f('int'))).startsWith('/m/inst/start(1).'), true);
});

test('mfluent — any instruction by its tid, and the shapes Java writes out by hand', () => {
    assert.equal(write(start_(1).inst_('/m/mach/inst/topology', [f('//32'), f('//35')], f('::a::b::'))),
        '/m/inst/start(1)./m/mach/inst/topology([//32,//35],::a::b::)');
    const built = start_(7).insts()[0];
    assert.equal(write(inst_(built)), '/m/inst/start(7)');
    assert.equal(write(start_(1).repeat_(start_(0).plus_(1), start_(0).gt_(3), true)),
        '/m/inst/start(1)./m/inst/repeat(code=>/m/inst/start(0)./m/inst/plus(1),until=>/m/inst/start(0)./m/inst/gt(3),emit=>true)');
    assert.equal(auto_(f('/a/b')).insts()[0].tid.toString(), '/m/inst/auto?rng=#{*}&dom=#{?}');
    assert.equal(write(start_(1).compose_(count_())), '/m/inst/start(1)./m/inst/count()');
    /* a parsed code composes by its own instructions, spelled as it was read */
    assert.equal(write(start_(1).compose_(parse('plus(2)'))), '/m/inst/start(1).plus(2)');
    idem(start_(1).repeat_(start_(0).plus_(1), start_(0).gt_(3), true));
});

test('mfluent — apply sends the written chain to the machine and answers the obj it gets back', async () => {
    const sent = [];
    const machine = (answer) => ({mtron: (text) => { sent.push(text); return Promise.resolve(answer); }});
    const value = await from_(f('~::instset/sugar')).apply(machine("[[' o ',mtrx:inst/hada]]"));
    assert.equal(sent.at(-1), '*~::instset/sugar');
    assert.ok(value.isLst());
    assert.equal(write(value), "[[' o ',mtrx:inst/hada]]");
    /* an empty answer is noobj, a failure a fail */
    assert.ok((await from_(f('/x')).apply(machine(''))).isNoObj());
    assert.ok((await from_(f('/x')).apply(machine(null))).isNoObj());
    assert.ok((await from_(f('/x')).apply(machine("fail::['no such address']"))).isFail());
    /* a machine that refuses passes the refusal on */
    await assert.rejects(from_(f('/x')).apply({mtron: () => Promise.reject(new Error('no answer in 8 s'))}), /no answer/);
});
