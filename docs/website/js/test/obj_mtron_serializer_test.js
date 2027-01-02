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
import { parse, write, real, int, quote, angleQuoted, deref, plain, writeCodeForm, FORMS, FULL_FORM, nextForm } from '../sdk/obj_mtron_serializer.js';
import { f } from '../sdk/furi.js';
import { Int, Real, Str, Uri, Lst, Rec, baseName, fromJSON, noobj } from '../sdk/mtron-obj.js';

function eq(actual, expected, label) { assert.equal(actual, expected, label); }
function t(cond, label) { assert.ok(cond, label); }

/* structural equality — parse(write(o)) must answer the same tree */
function same(a, b) {
    if (a == null || b == null) return a === b;
    if (a.constructor !== b.constructor) return false;
    if ((a.tid == null) !== (b.tid == null)) return false;
    if (a.tid != null && a.tid.toString() !== b.tid.toString()) return false;
    if ((a.vid == null) !== (b.vid == null)) return false;
    if (a.vid != null && a.vid.toString() !== b.vid.toString()) return false;
    if (a.isNoObj()) return b.isNoObj();
    if (a.isBool() || a.isInt() || a.isReal() || a.isStr() || a.isFail()) return a.js === b.js;
    if (a.isUri()) return a.js.toString() === b.js.toString();
    if (a.isBytes()) return a.js.length === b.js.length && a.js.every((x, i) => x === b.js[i]);
    if (a.isRel()) return same(a.js[0], b.js[0]) && same(a.js[1], b.js[1]);
    if (a.isLst() || a.isObjs())
        return a.js.length === b.js.length && a.js.every((x, i) => same(x, b.js[i]));
    if (a.isRec()) {
        if (a.js.size !== b.js.size) return false;
        for (const [k, v] of a.js) {
            const bk = [...b.js.keys()].find((kk) => kk.toString() === k.toString());
            if (bk === undefined || !same(v, b.js.get(bk))) return false;
        }
        return true;
    }
    if (a.isType()) return same(a.js[0], b.js[0]) && same(a.js[1], b.js[1]);
    if (a.isInst()) {
        if (!same(a.args(), b.args())) return false;
        if ((a.f() == null) !== (b.f() == null)) return false;
        return a.f() == null || same(a.f(), b.f());
    }
    if (a.isCode()) return a.js === b.js;
    return true;
}
function rt(text, label) {
    const a = parse(text);
    const w = write(a);
    const b = parse(w);
    assert.ok(same(a, b), 'round-trip ' + label + '\n  in:  ' + text + '\n  out: ' + w);
}
/* write(text) is the exact Java spelling */
function exact(text, label) {
    assert.equal(write(parse(text)), text, label);
}

test('obj_mtron_serializer', () => {
    /* ---- every mono type + noobj + fail ---- */
exact('29', 'int');
exact('-100', 'negative int');
exact('12.345', 'real');
exact('704.0', 'integral real keeps .0');
exact('true', 'bool true');
exact('false', 'bool false');
exact('0xaf34', 'bytes');
exact("'a simple string'", 'str');
exact('noobj', 'noobj');
exact("fail::['boom']", 'fail');
exact("fail::['boom']@a3f91c2b", 'fail with vid');

/* ---- base-tid elision ---- */
{
    const o = parse('29');
    t(o.isInt() && o.tid.toString() === 'int', '29 is Int with base tid int');
    t(o.isBaseTid(), 'Int isBaseTid');
}
{
    const o = parse('mB::704.0');
    t(o.isReal() && o.js === 704 && o.tid.toString() === 'mB', 'mB::704.0 is Real with tid mB');
    t(!o.isBaseTid(), 'non-base tid is not a base tid');
}
/* a base type is named by its small uri or its big uri under /m; a path that only ends in one is a type of its own */
for (const [written, base] of [['/m/int::7', true], ['/x/y/int::7', false], ['/m/x/int::7', false], ['int::7', true]]) {
    const o = parse(written);
    eq(o.isBaseTid(), base, written + (base ? ' is' : ' is not') + ' of a base type');
    eq(write(o), base ? '7' : written, written + (base ? ' writes as its value' : ' keeps its type'));
    eq(baseName(o.tid), base ? 'int' : null, 'the base type ' + written + ' names');
}
eq(fromJSON({_bid: '/m/int', _tid: {uri: '/x/y/int'}, _value: 7}).isBaseTid(), false, 'a /x/y/int read from json keeps its type');
eq(write(parse('int{42}::7')), '{42}7', 'base tid with a point is elided to {point}value');
eq(write(parse('real::2.12')), '2.12', 'base real tid elided');
eq(write(parse('bool::true')), 'true', 'base bool tid elided');
eq(write(parse("str::'round;trip'")), "'round;trip'", 'base str tid elided');
eq(write(parse('uri::a/b/c')), 'a/b/c', 'base uri tid elided');

/* ---- comments and a source header are dropped, as the java reader drops them ---- */
eq(write(parse("[== | [std:out=>'3'] | ==] 1")), '1', 'an answer that printed leads with its std:out, which the reader drops');
eq(write(parse("[== | [std:out=>'| ==] x'] | ==] [a=>1]")), '[a=>1]', 'a | ==] inside the header\'s str does not end it');
eq(write(parse('[== | [std:out=>"""two\nlines"""] | ==] 2')), '2', 'a multi-line std:out rides a """ str');
eq(write(parse('[== a note ==] 2 [-- and a line comment')), '2', 'a [== comment and a [-- line comment are dropped');
assert.throws(() => parse("[== | [std:out=>'x'] 1"), 'an unclosed header is no comment, as the java reader reads it');

/* ---- tid::value@vid with and without vid ---- */
{
    const o = parse('nat::29@/usr/marko/age');
    t(o.isInt() && o.tid.toString() === 'nat' && o.vid.toString() === '/usr/marko/age', 'tid::value@vid');
    t(o.hasVID(), 'hasVID true');
}
{
    const o = parse('mB::704.0');
    t(!o.hasVID(), 'no vid -> hasVID false');
}
exact('nat::29@/usr/marko/age', 'tid::value@vid spelling');

/* ---- uri bracketing ---- */
exact('<>', 'empty uri');
exact('<{2}>', 'a uri that only counts');
exact('<{2}/a/b>', 'a value leading with its span');
exact('<a b/c>', 'a space forces the wrap');
exact('<+/x>', 'a leading wildcard is wrapped');
exact('<#/multi>', 'a leading # is wrapped');
exact('<a.b.c>', 'a dot is wrapped');
exact('<user@mail>', 'an @ is wrapped');
exact('<ws://user@host:8555/mtron>', 'user-info authority wrapped');
exact('a/b/c', 'a plain uri stays bare');
exact('<a/b/c{3}>', 'a uri\'s own point is written inside its brackets (Java: a/b/c + a/b/c is <a/b/c{2}>)');
eq(write(parse('a/b/c{3}')), '<a/b/c{3}>', 'a bare trailing point reads as the uri\'s own point');
exact('</a?b=1>', 'a uri carrying a query is bracketed: bare, the query reads on into what follows');
exact('::a::b::', 'a location reads bare from its anchor');
exact('//0::a::/x', 'a host\'s location reads bare from its anchor');
exact('<ws://h:8555::a::>', 'a location a transport leads is bracketed');
exact('</pod/Data::Dumper>', 'data holding a :: is bracketed: bare, it reads as a type\'s ascription');
exact('<::a::{b,c}::>', 'a branched machine label is bracketed');
exact('a/x{*}/b', 'a segment\'s open span is no branch, so the uri stays bare, as Java\'s requiresQuoting reads it (hasBranches skips Singleton.openSpan)');
exact('<::a{2}>', 'a location\'s point is bracketed');
exact('int{4}::T', 'a type\'s point trails its name bare');
exact('<::a::proc>::T', 'a located type name is bracketed before its ::T');
exact('/a/b@</t/0x4b845e73?trip=3&hop=0>', 'a bare uri ends at @: what follows is its vid');
exact('<Robertson–Seymour_theorem>', 'a character the bare reader refuses is wrapped, as Java\'s mParser.bareUriChar reads it: an en dash');
exact('<Graph_(discrete_mathematics)>', 'a parenthesis is wrapped: bare, a(b) reads as a call');
exact('<a;b>', 'a semicolon is wrapped: bare, a;b reads as two statements');
exact('<a𝔸b>', 'a letter outside the BMP is wrapped, as Java tests each UTF-16 unit');
exact('Dénes_Kőnig', 'a letter outside ASCII stays bare');
exact('<-ism>', 'a uri led by a sugar\'s character is wrapped: bare, -ism reads as minus(ism)');
exact('<*a>', 'a leading * is wrapped: bare, *a reads as from(a)');
exact('<!a>', 'a leading ! is wrapped: bare, !a reads as auto(a)');
exact('<_id>', 'a leading _ is wrapped: bare, _ reads as id()');
exact('<true>', 'a <true> is a uri, a true a bool: a uri a literal\'s keyword spells is wrapped');
exact('<trueform>', 'a uri a literal\'s keyword leads is wrapped: Java\'s reader takes the keyword at the head of a word');
exact('<noobjx>', 'a uri noobj leads is wrapped');

/* ---- an instruction head's rng<=dom, every form Java's parser reads (mParser.m_furi_inst_dom_rng) ---- */
{
    /* the typing a head reads, [rng, dom]: null where a side is left out, so it keeps its default */
    const typing = (text) => {
        const tid = parse(text).tid;
        return [tid.hasRng() ? tid.rng().toString() : null, tid.hasDom() ? tid.dom().toString() : null];
    };
    assert.deepEqual(typing('ping?/m/math/time<=(uri::T)'), ['/m/math/time', null], 'rng<=: the dom left out is no dom');
    assert.deepEqual(typing('x?<=int(int)'), [null, 'int'], '<=dom: the rng left out is no rng');
    assert.deepEqual(typing('x?int<=str()'), ['int', 'str'], 'rng<=dom');
    assert.deepEqual(typing('x?{2}<={3}()'), ['#{2}', '#{3}'], 'a coefficient alone is the unstated type # in that amount');
    assert.deepEqual(typing('x?{3}()'), [null, '#{3}'], 'a coefficient alone with no arrow is the dom');
    assert.deepEqual(typing('x{?}?int<=(1)'), ['int', null], 'the query opens at the top-level ?, never one in the point');
    eq(parse('x?{0}<=str()').tid.rng().isZero(), true, 'a {0} side is the zero type');
    eq(parse('a().{?}x?int<=(1)').insts()[1].tid.toString(), '{?}x?rng=int', 'and in a chain, past a leading span');
}
exact('[x{?}?int<=(1)]', 'the point is written before the query');
exact('[plus{3}(34)]', 'an instruction\'s point trails its name (Java\'s generateInstHead)');
exact('[/m/web/inst/ping?/m/math/time<=(uri::T)]', 'rng<=: the dom left out keeps its default and gains no =');
exact('[/m/web/inst/format?/m/str<=/m/web/mime/markdown()]', 'rng<=dom');
exact('[x?<=int(int)]', '<=dom: the rng left out');
exact('[x?{0}<=str()]', 'a {0} side is the zero type');
exact('[count?int<=#{*}()]', 'a coefficient side as Java writes it');
eq(write(parse('[x?{2}<={3}()]')), '[x?#{2}<=#{3}()]', 'a coefficient alone is the unstated type # in that amount');
eq(write(parse('[x?{3}()]')), '[x?<=#{3}()]', 'a coefficient alone with no arrow is the dom');
eq(write(parse('[x?<=()]')), '[x()]', 'both sides left out is the default typing');
eq(write(parse('[x?int<=int&k=v(1)]')), '[x?int<=int&k=v(1)]', 'the arrow leads; the other keys follow it');
eq(write(parse('[x?/m/lst[/m/real]<=(1)]')), '[x?/m/lst[/m/real]<=(1)]', 'a generic rng keeps its brackets');
exact('<user@mail>@abc', 'a wrapped value carries its vid outside the brackets');

/* ---- what the machine's own inst table spells (*<::instset/inst>, 2026-12-09), each row as Java wrote it ---- */
exact('[/m/inst/branch?B{*}<=A{?}({*}uri::T=>B{+}::T)]', 'named args are a rec, its entries bare in the parens (m_inst_b)');
exact('[/m/inst/repeat?A{*}<=A&monad_out=+&monad_in=+({?}esc=>A{*}::T,code=>A{*}::T,{?}until=>bool::T,{?}emit=>bool::T)]',
    'an optional named arg keeps its {?} bare before its name');
exact('[!<#{?}>::T,!*<#{?}>::T,!@<#{?}>::T,*uri::T]', 'a sugar\'s arg is an obj: a type keeps its ::T');
exact('rec::T[?[{?}provider=>uri::T,host=>uri::T]]', 'an optional field keeps its {?} bare before its name');
exact('[/m/inst/choose([/m/inst/isa(rec::T[?[{?}model=>uri::T]]@model)=>/m/inst/id(),/m/inst/isa(<#>::T)=>/m/inst/count()])]',
    'a key ends at the => at its own depth, never at one inside it');
exact('[{?}theory=>[uri::T[/m/inst/union(ring,field)]@theory_form=>rec::T[?[{?}law=>lst[{+}law]::T]]@theory]]',
    'a key the uri grammar cannot read writes back as it was read');
exact("['items[0].name'=>1]", 'a quoted key the uri grammar cannot read stays quoted');
exact('[x((a=>b))]', 'a positional rel is wrapped, as Java writes it: bare, x(a=>b) reads back as a named arg');
/* a key keeps its spelling in the rec that read it: f() interns '' and <> into one fURI, {0} and <{0}> into another */
{
    const first = parse("[''=>1]");
    exact('[<>=>2]', 'a spelling read in one rec never follows an interned key into another');
    eq(write(first), "[''=>1]", 'nor does another rec\'s reading of that key respell the first');
}
exact('[<{0}>=>1]', 'a <{0}> key keeps its spelling');
exact('[{0}=>1]', 'and a {0} key its own');
exact('[<{0}>=>1]', 'whichever was read first');
exact('[<{2}/a/b>=>1]', 'a key read bracketed keeps its brackets: bare, {2}/a/b is two /a/b');
exact('[x(<{2}/a/b>=>1)]', 'and so does a named arg\'s');
exact("[x(')')=>1]", 'a key\'s quoted text is skipped whole: the bracket in it closes nothing');
exact('[<a(b>=>1]', 'a key\'s <…> is skipped whole: the bracket in it opens nothing');
eq(writeCodeForm('[/m/inst/choose([/m/inst/isa?/m/bool<=(int::T)=>/m/inst/id?A<=A()])]', FORMS[3]),
    '[choose([isa(int::T)=>id()])]', 'a key read as an instruction is written in the form its value is');
{
    const kind = (o) => (o == null ? null : o.constructor.name);
    const args = (text) => {
        const a = parse(text).args();
        return [kind(a), ...(a.isRec() ? [...a.js.keys()].map(String) : a.js.map(kind))];
    };
    assert.deepEqual(args('repeat({?}esc=>A{*}::T,code=>A{*}::T)'), ['Rec', '{?}esc', 'code'], 'named args read as the inst\'s rec of args');
    assert.deepEqual(args('x((a=>b))'), ['Lst', 'Rel'], 'a wrapped rel is a positional arg, never a named one');
    const auto = parse('!<#{?}>::T');
    assert.deepEqual([kind(auto), kind(auto.arg(0))], ['Inst', 'Type'], 'the auto sugar\'s arg is the type, not a uri the ::T trails');
    const rel = parse('*a=>b::T');
    assert.deepEqual([kind(rel), kind(rel.js && rel.js[0]), kind(rel.js && rel.js[1])], ['Rel', 'Inst', 'Type'],
        'a :: after a rel\'s => is its rhs\'s, never the sugar arg\'s');
    /* a key built in js, never read, wears its span as Java writes an optional field */
    eq(write(new Rec(new Map([[f('{?}host'), new Int(1, f('int'), null)]]), f('rec'), null)), '[{?}host=>1]',
        'a built key\'s span is written bare before its name');
}

/* ---- lst / rec / rel / objs ---- */
exact('[1,2,3]', 'lst');
exact('[,]', 'empty lst');
exact('[a=>1,b=>2]', 'rec');
exact('[=>]', 'empty rec');
exact('a=>b', 'rel');
exact('(a=>b)=>c', 'nested rel');
exact('{1,2,3}', 'objs');
exact('{true,false,{1,0},{-100,12.35,-12.35}}', 'objs of mixed values');
exact('{/space,/memory/space/usr/marko}', 'objs of bare uris');
eq(write(parse('{,}')), 'noobj', 'empty objs is noobj');

/* ---- types ---- */
{
    const o = parse('uri::T');
    t(o.isType() && o.tid.toString() === 'uri' && !o.hasVID(), 'base type');
    t(!o.hasPredicate() && !o.hasConstructor(), 'no predicate/constructor');
}
{
    const o = parse('int::T[?>0]');
    t(o.isType() && o.hasPredicate() && !o.isIsaPredicate(), 'raw predicate');
    t(o.predicate().isCode() && o.predicate().js === '?>0', 'predicate is the raw code');
}
{
    const o = parse('rec::T[?[name=>str::T,age=>int::T]]@fox');
    t(o.isIsaPredicate(), 'isa predicate detected');
    t(o.vid.toString() === 'fox' && o.tid.toString() === 'rec', 'tid refines rec, vid names fox');
    const po = o.isPredicateObj();
    t(po != null && po.isRec() && po.js.size === 2, 'isPredicateObj is the field rec');
    t([...po.js.keys()].map((k) => k.toString()).join(',') === 'name,age', 'field keys name,age');
}
exact('int::T', 'base type spelling');
exact('uri::T', 'uri base type spelling');
exact('int::T[?>0]', 'refinement predicate spelling');
exact('rec::T[?[name=>str::T,age=>int::T]]@fox', 'isa predicate spelling');
exact('{2}int{3}::T', 'a type that leads with its span');
exact('lst[{3}int{2}]::T', 'a slot run span lives in the poly');
exact('int::T[][plus(1)]', 'constructor with the [] separator');
exact('int::T[?>0][plus(1)]', 'predicate then constructor');

/* ---- regression: a `::` inside a nested isa-predicate rec must not leak past
   the value's own closing bracket into the next list element ---- */
for (const s of [
    '[/m/space::T[?[host=>uri::T]],nat::T]',
    '[/m/space::T[?[host=>uri::T,driver=>uri::T]]@/m/db/tble/space/tblespace,nat::T]',
]) {
    const o = parse(s);
    t(o.isLst() && o.js.length === 2, 'two-element lst: ' + s);
    t(o.isLst() && o.js[0].isType() && o.js[0].isIsaPredicate(), 'first is a type with an isa predicate: ' + s);
    t(o.isLst() && o.js[1].isType() && o.js[1].tid.toString() === 'nat', 'second is nat::T: ' + s);
    eq(write(o), s, 'byte-identical round-trip: ' + s);
}

/* ---- regression: the `<=` arrow must not be read as an angle-uri opener, so a
   constructor carrying `<=` and a `{…}` body stays inside its list element ---- */
for (const s of [
    '[/m/space::T[ctor?x],int::T]',
    '[/m/space::T[ctor?x<=(y)],int::T]',
    '[/m/space::T[ctor?x{<j>}],int::T]',
    '[/m/space::T[ctor?x<=(y){<j>}],int::T]',
]) {
    const o = parse(s);
    t(o.isLst() && o.js.length === 2, 'two-element lst (<= arrow): ' + s);
    t(o.isLst() && o.js[0].isType() && o.js[0].hasPredicate(), 'first is a type with a predicate body: ' + s);
    t(o.isLst() && o.js[1].isType() && o.js[1].tid.toString() === 'int', 'second is int::T: ' + s);
    eq(write(o), s, 'byte-identical round-trip (<= arrow): ' + s);
}

/* ---- instruction signatures ---- */
{
    const o = parse('plus(1,2)');
    t(o.isInst() && o.name().toString() === 'plus', 'inst name');
    t(o.args().isLst() && o.args().js.length === 2, 'two args');
    t(o.arg(0).isInt() && o.arg(0).js === 1 && o.arg(1).js === 2, 'arg(0)/arg(1)');
}
{
    const o = parse('as?/m/bool<=/m/bool(bool::T)');
    t(o.name().toString() === 'as', 'typed inst name');
    t(o.rng().toString() === '/m/bool' && o.dom().toString() === '/m/bool', 'rng and dom');
    t(o.arg(0).isType() && o.arg(0).tid.toString() === 'bool', 'a type argument');
}
exact('plus(1,2)', 'inst spelling');
exact('as?/m/bool<=/m/bool(bool::T)', 'rng<=dom inst spelling');
exact('*x', 'from sugar');
exact('!x', 'auto sugar');
exact('!*x', 'auto_from sugar');
exact('!@x', 'auto_at sugar');
exact('plus(1){f}', 'inst body');
exact('{0,4}plus(1)', 'spanned inst keeps its span');
exact('start(0).plus(2)', 'a code chain');

/* ---- regression: a resolved chain carries a vid on each inst
   (inst@vid.inst@vid …); it must parse as one code, not drop the tail ---- */
{
    const chain = '/m/inst/start?/m/int<={0}(1)@<0>./m/inst/plus?/m/int<=/m/int(10)@<1>./m/inst/mult?/m/int<=/m/int(20)@<2>';
    const o = parse(chain);
    t(o.isCode() && o.js === chain, 'a resolved chain is one code, not the first inst');
    eq(write(o), chain, 'resolved chain round-trips byte-identical');
}
{
    const one = '/m/inst/start?/m/int<={0}(1)@<0>';
    const o = parse(one);
    t(o.isInst() && o.vid.toString() === '0', 'a lone inst keeps its vid (still an inst)');
}

/* ---- Code.insts(): a chain decomposes into its insts, losslessly ---- */
{
    const chain = '/m/inst/start?/m/int<={0}(1)@<0>./m/inst/plus?/m/int<=/m/int(10)@<1>./m/inst/mult?/m/int<=/m/int(20)@<2>';
    const code = parse(chain);
    const insts = code.insts();
    t(code.isCode() && insts.length === 3, 'a code chain decomposes into three insts');
    t(insts[0].name().toString() === '/m/inst/start' && insts[0].vid.toString() === '0', 'start keeps its name and vid');
    t(insts[1].rng().toString() === '/m/int' && insts[1].dom().toString() === '/m/int', 'plus keeps its rng and dom');
    eq(insts.map((i) => write(i)).join('.'), chain, 'insts().map(write).join(".") round-trips the chain');
}
{
    const one = parse('/m/inst/plus(10)');
    t(one.isInst() && one.insts().length === 1 && one.insts()[0] === one, 'an inst is its own one-element insts()');
    const num = parse('29');
    t(num.insts().length === 0, 'a non-call has no insts()');
}

/* ---- the name-form toggle: four presentations of one resolved chain ---- */
{
    const chain = '/m/inst/start?/m/int<={0}(1)@<0>./m/inst/plus?/m/int<=/m/int(10)@<1>./m/inst/mult?/m/int<=/m/int(20)@<2>';
    const forms = [
        chain,                                                                  // [D] full
        'start?int<={0}(1)@<0>.plus?int<=int(10)@<1>.mult?int<=int(20)@<2>',    // [C] short names
        'start?int<={0}(1).plus?int<=int(10).mult?int<=int(20)',               // [B] no vids
        'start(1).plus(10).mult(20)',                                           // [A] bare
    ];
    FORMS.forEach((f, i) => eq(writeCodeForm(chain, f), forms[i], 'form ' + i + ' of a resolved chain'));
    eq(writeCodeForm(chain, nextForm(FULL_FORM)), forms[1], 'nextForm walks full → short');
    eq(writeCodeForm(chain, nextForm(nextForm(FULL_FORM))), forms[2], 'nextForm walks short → typed');
    eq(writeCodeForm('[' + chain + ']', FORMS[3]), '[' + forms[3] + ']', 'a [chain] list renders its element in the form');
}

/* ---- round-trip on a diverse set (parse(write(o)) ≡ o) ---- */
for (const s of [
    '29', '-100', '12.345', '704.0', 'true', 'false', 'noobj', '0x0a0b',
    "'a simple string'", '"a \'quoted\' word"', '"""line one\nline two"""',
    'a/b/c', '<a.b.c>', '<user@mail>', '<{2}/a/b>', '<>',
    'nat::29@/usr/marko/age', 'mB::704.0',
    '[1,2,3]', '[,]', '[a=>1,b=>2]', '[=>]', 'a=>b', '(a=>b)=>c', '{1,2,3}',
    '{3}5{3}', '5{3}', '{2}2.5{2}', '0x0102{2}',
    'int::T', 'uri::T', 'int::T[?>0]', 'rec::T[?[name=>str::T,age=>int::T]]@fox',
    '{2}int{3}::T', 'lst[{3}int{2}]::T',
    'plus(1,2)', 'as?/m/bool<=/m/bool(bool::T)', '*x', '!x', '!*x', '!@x',
    'plus(1){f}', 'start(0).plus(2)', 'rec::[op=>plus(2).mult(7),n=>3]',
]) rt(s, 'round-trip ' + s);

/* ---- string quoting: every shape survives write()->read() ---- */
for (const [lit, val] of [
    ["''", ''],
    ["'a'", 'a'],
    ["' '", ' '],
    ["'  x  '", '  x  '],
    ["'a b c'", 'a b c'],
    ['"""abc"""', 'abc'],
    ['"it\'s"', "it's"],
    ["'say \"hi\"'", 'say "hi"'],
    ['"""it\'s a "quoted" word"""', 'it\'s a "quoted" word'],
    ["'\"\"\"'", '"""'],
    ["'a\"\"\"b'", 'a"""b'],
    ["'ends in a quote\"'", 'ends in a quote"'],
    ["'\\\\'", '\\'],
    ["'a\\\\b'", 'a\\b'],
    ["'\\\\s'", '\\s'],
    ["'trailing\\\\'", 'trailing\\'],
]) {
    const o = parse(lit);
    const w = write(o);
    const back = parse(w);
    t(o.isStr() && back.isStr() && back.js === val, 'str round-trip ' + lit + ' => ' + w);
}

/* ---- the writer helpers stay exported for plain-JS callers ---- */
eq(real(12.0), '12.0', 'real helper keeps .0');
eq(int(12.9), '12', 'int helper truncates');
eq(quote('hello'), "'hello'", 'quote helper');
eq(quote("a'b"), '"a\'b"', 'quote helper with a single quote');

/* ---- built objs serialize structurally ---- */
eq(write(new Int(29, f('int'), null)), '29', 'write Int');
eq(write(new Int(29, f('nat'), f('/usr/marko/age'))), 'nat::29@/usr/marko/age', 'write typed Int');
eq(write(new Real(704, f('mB'), null)), 'mB::704.0', 'write Real keeps .0');
eq(write(new Str("a'b", f('str'), null)), '"a\'b"', 'write Str');
eq(write(new Uri(f('/a/b'), f('uri'), null)), '/a/b', 'write Uri (plain path stays bare)');
eq(write(new Uri(f('a.b.c'), f('uri'), null)), '<a.b.c>', 'write Uri (a dot forces the wrap)');
eq(write(new Uri(f('='), f('uri'), null)), '=', 'write Uri (a leading = stays bare: no bracket opens on =)');
eq(write(new Lst([], f('lst'), null)), '[,]', 'write empty Lst');
eq(write(new Rec(new Map(), f('rec'), null)), '[=>]', 'write empty Rec');
{
    const rec = new Rec(new Map([[f('a'), new Int(1, f('int'), null)]]), f('rec'), null);
    eq(write(rec), '[a=>1]', 'write Rec');
    t(parse(write(rec)).isRec(), 'built rec round-trips');
}

});

/* ---- a uri QUERY ARG carries quoted text and polys ----
   `!*bash?reject=['rm','git']` is one token: the bare-uri scan used to stop at the
   comma INSIDE the arg list, which closed the enclosing rec one `]` early — the
   fields after the arg (to=>, on_before_chat=>, …) then vanished, and the text that
   was left over parsed as a stray rel. A live agent's tool feature is exactly this
   shape, so the whole feature list read back one member short (a `rel` named
   `tool_feature`). */
test('a uri query arg keeps its quoted polys', () => {
    const text = "[tool=>[!*bash?reject=['rm','git'],!*read_file],to=>/m/inst(id())]";
    const rec = parse(text);
    const keys = [...rec.js.keys()].map(String);
    eq(keys.join(','), 'tool,to', 'the fields after the query arg survive');
    const tool = rec.js.get([...rec.js.keys()][0]);
    eq(tool.js.length, 2, 'the list keeps both members');
    t(write(rec).includes("reject=['rm','git']"), 'the arg round-trips: ' + write(rec));
    /* the same shape at the tail: an empty rec after the query-arg member survives */
    const list = parse("[bash_feature::[tool=>[!*bash?reject=['rm']]],system_feature::[=>]]");
    eq(list.js.length, 2, 'the member after the query-arg rec survives');
    eq(list.js[1].tid.toString(), 'system_feature', 'and keeps its tid');
});

test('an inst head carries a bracket-valued query arg whole', () => {
    /* the compiler panel's rewriter list holds rules like
       `law_bsp?/m/code{?}<=/m/code&pre=[/m/db/+/inst/rewrite]()`: the head's query arg is
       a poly, and stopping at its `]` left the call's `()` as trailing input, so the whole
       list failed to read ("trailing input at 1995") and the compiler showed that instead
       of its stages. */
    const list = parse("[/m/inst/rewrite/law_bsp?/m/code{?}<=/m/code&zindex=500&pre=[/m/db/+/inst/rewrite]()]");
    eq(list.js.length, 1, 'the rule is one member');
    const rule = list.js[0];
    t(rule.isInst(), 'the member is an instruction');
    eq(rule.name().toString(), '/m/inst/rewrite/law_bsp', 'the head is the name before its query');
    t(write(list).includes('pre=[/m/db/+/inst/rewrite]'), 'the bracket arg round-trips: ' + write(list));
    const call = parse("f?x=['a]b']()");
    t(call.isInst(), 'a bracket inside a quoted arg does not close the head');
    eq(write(call), "f?x=['a]b']()", 'the quoted bracket round-trips');
    /* the call's own delimiter is the `(` at depth zero: a paren or comma INSIDE the arg
       is part of the head, not its end */
    const nested = parse("f?x=[a(1),b]()");
    t(nested.isInst(), 'a paren and comma inside the arg do not end the head');
    eq(write(nested), "f?x=[a(1),b]()", 'the nested call round-trips');
});

test('reader — malformed text is an error, never a value', () => {
    /* while the fail::[…] reader shared the name of the reader's error helper, none of
       these threw: [1,,2] read as [1,<>,2], a lone quote as noobj, and an unterminated
       string inside brackets looped forever */
    assert.throws(() => parse('[1,,2]'), /empty list entry/);
    assert.throws(() => parse("'never closed"), /unterminated string/);
    assert.throws(() => parse('[a=>1'), /expected/);
});

test('reader — a fail value still reads as a fail, with its causes', () => {
    const failed = parse("fail::['no route']['ws://ginger.local:8555 refused']");
    assert.ok(failed.isFail());
    assert.equal(failed.js, 'no route');
    assert.equal(failed.cause.js, 'ws://ginger.local:8555 refused');
    assert.equal(write(failed), "fail::['no route']['ws://ginger.local:8555 refused']");
});

test('deref and angleQuoted — an address in an expression is quoted exactly once', () => {
    assert.equal(angleQuoted('/usr/dr/today'), '</usr/dr/today>');
    assert.equal(angleQuoted('</usr/dr/today>'), '</usr/dr/today>', 'a quoted spelling is not quoted again');
    assert.equal(angleQuoted(f('~/network').extend('trace')), '<~/network/trace>');
    assert.equal(deref('/memory/space/usr/dr'), '*</memory/space/usr/dr>');
    assert.equal(deref(f('/usr/dr/person').q('docq', '')) + '.-<[>>desc]', '*</usr/dr/person?docq>.-<[>>desc]');
});

test('plain — an obj as plain js: uris spelled, recs keyed, code as its mtron text', () => {
    const card = parse("obj_card::[tid=></m/mach/machine>,vid=></.>,label=>'machine',span=>[col=>4],tags=>[a,b],pair=>(1=>2)]");
    assert.deepEqual(plain(card), {tid: '/m/mach/machine', vid: '/.', label: 'machine', span: {col: 4}, tags: ['a', 'b'], pair: [1, 2]});
    assert.equal(plain(noobj), null);
    const code = parse('[a=>/m/inst/map(1)./m/inst/plus(2)]').at('a');   // a rec value the machine answers
    assert.equal(plain(code), '/m/inst/map(1)./m/inst/plus(2)');
});

test('reader — a value that starts at a machine anchor is a location, never a type', () => {
    /* the machine writes locations bare (docs/design/furi-location-data.md §12): a page's cards carry
       vid=>:: and vid=>~::net, and a vid after @ reads by the same anchor rule */
    for (const text of ['[vid=>::,net=>~::net,host=>//0::a::/x,data=>::a::b::/age]',
                        'nat::29@::a::b::/age', 'int{4}::T@::a::', 'x@//0::c::/y', 'machine::[name=>root]@::'])
        assert.equal(write(parse(text)), text, text);
    const card = parse('obj_card::[tid=>/m/mach/machine,vid=>::,label=>\'machine\']');
    assert.equal(card.at('vid').isUri(), true);
    assert.deepEqual(card.at('vid').js.machine(), ['']);
    assert.equal(parse('nat::29@::a::b::/age').tid.toString(), 'nat', 'a name before :: still types the value');
});

test('reader — a quoted key the uri grammar cannot read keeps its text, and the rec still reads', () => {
    /* a quoted key is a str, and its text goes through f(), where a poly closes the uri but for its point: these keys
       keep their text whole rather than failing the rec's read (an instset panel's rec holds such keys) */
    const rec = parse("['user[address][city]'=>'Tokyo','items[0].name'=>1,'report [final].pdf'=>3,name=>4]");
    assert.deepEqual(plain(rec), {'user[address][city]': 'Tokyo', 'items[0].name': 1, 'report [final].pdf': 3, name: 4});
});


test('reader — a str decodes the escapes the Java mParser decodes, and no other', () => {
    /* unescape decodes \\, \' and \" alone: a regex's \s, a path's C:\temp and a written \n keep their two characters */
    for (const text of ['C:\\temp', 'a\\sb', 'line\\nbreak', "it's", 'say "hi"', 'back\\\\slash', 'trailing\\'])
        assert.equal(parse(quote(text)).js, text, 'the writer and the reader round trip ' + JSON.stringify(text));
    assert.equal(parse("'a\\'b'").js, "a'b", 'an escaped delimiter is the delimiter');
    assert.equal(parse("'C:\\temp'").js, 'C:\\temp', 'a \\t is the two characters, as Java reads it');
    /* a quoted str takes a line break as itself, as Java's m_str does: the writer leaves one in single quotes when
       triple quotes cannot carry the value (it holds """ or ends with ") */
    assert.equal(parse("'one\ntwo'").js, 'one\ntwo');
    const held = 'a """ b\nc';
    assert.equal(parse(quote(held)).js, held, 'a value triple quotes cannot carry round trips through single quotes');
});
