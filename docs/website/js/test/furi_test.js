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
import { cInt, f, fURI } from '../sdk/furi.js';
import { sharedRows as resourceRows } from './shared_rows.js';

/* the rows Java's fURITest reads (@CsvFileSource): one file, two ports, so a grammar change reaches both.
   a cell that is empty or "null" is null and a cell that is "" the empty string, as JUnit reads a file (its quote is
   ", where @CsvSource's is '); a line opening with # is a comment */
function sharedRows(name) {
    return resourceRows('furi/' + name)
        .map((cells) => cells.map((cell) => (cell === '' || cell === 'null' ? null : cell === '""' ? '' : cell)));
}

function eq(actual, expected, label) { assert.equal(actual, expected, label); }
function t(cond, label) { assert.ok(cond, label); }

test('furi', () => {
    /* ---- builder ---- */
    eq(f().scheme('http').host('localhost').port(8555).path(['a', 'b']).toString(),
        'http://localhost:8555/a/b', 'builder scheme/host/port/path');
    eq(f('').scheme('http').host('localhost').port(8555).toString(), 'http://localhost:8555', 'builder authority only');
    eq(f().scheme('http').host('ginger').toString(), 'http://ginger', 'builder no port');

    /* ---- parse / round-trip ---- */
    for (const s of [
        'http://localhost:8555/a/b',
        'ws://hostB:8555/usr/x',
        'loop:/x',
        'fs:README.txt',
        '/usr/marko/age',
        'relative/path',
        'person[ninja]',
        '/a/{b,c}/d',
        '/m/int{3}',
        '{2}int{3}',
        '//ginger/mtron',
        '[::1]:8555/x',
        '/a/',
    ]) {
        eq(f(s).toString(), s, 'round-trip ' + s);
    }

    /* ---- canonical query ordering (rng, dom, args, then reverse-alpha) ---- */
    eq(f('inst?dom=int&rng=int&z=9&a=1').toString(), 'inst?rng=int&dom=int&z=9&a=1', 'query canonical order');
    eq(f('inst?int<=int').toString(), 'inst?rng=int&dom=int', 'rng<=dom shorthand canonicalizes');
    eq(f('inst[int,rec]?rng=int&dom=int').toString(), 'inst[int,rec]?rng=int&dom=int', 'args component');
    eq(f('/a?k=v').q('k2', 'v2').toString(), '/a?k2=v2&k=v', 'addQ sorts into canonical position');
    eq(f('/a?k=v').removeQ('k').toString(), '/a', 'removeQ');

    /* ---- matching ---- */
    t(f('/a/b').test(f('/a/+')), 'path + wildcard matches one');
    t(f('/a/b/c').test(f('/a/#')), 'path # wildcard matches rest');
    t(!f('/a').test(f('/a/b')), 'shorter does not match longer');
    t(!f('/a/b').test(f('/a')), 'longer does not match shorter');
    t(f('/a/b').test(f('#')), '# matches anything');
    t(f('/a/b').bimatches(f('/a/+')), 'bimatches');
    t(f('ws://host:8555/a').test(f('ws://+:8555/a')), 'host + wildcard');
    t(f('/a{2}').test(f('/a{1,3}')), 'coefficient within');

    /* ---- path ops ---- */
    eq(f('a/b').extend('c').toString(), 'a/b/c', 'extend');
    eq(f('a/b').extend('c/').toString(), 'a/b/c/', 'extend branch');
    eq(f('a/b/c').retract(1).toString(), 'a/b', 'retract');
    eq(f('a/b/c').pretract(1).toString(), 'b/c', 'pretract');
    eq(f('a/b').prepend('x').toString(), 'x/a/b', 'prepend');
    eq(f('a/b/c').head(2).toString(), 'a/b', 'head');
    eq(f('a/b/c').tail(2).toString(), 'b/c', 'tail');
    eq(f('a/b').asAbsolute().toString(), '/a/b', 'asAbsolute');
    eq(f('/a/b').asRelative().toString(), 'a/b', 'asRelative');
    eq(f('a/b').asBranch().toString(), 'a/b/', 'asBranch');
    eq(f('a/b/').asNode().toString(), 'a/b', 'asNode');
    eq(f('a//b').trim().toString(), 'a/b', 'trim');

    /* ---- dot resolution / identity ---- */
    eq(f('a/b/../c').resolve().toString(), 'a/c', 'resolve dot fold');
    eq(f('a/./b').resolve().toString(), 'a/b', 'resolve . fold');
    t(f('.').isId(), '`.` is the identity');
    t(f('a/b/../c').equals(f('a/c')), 'equality after resolve');
    t(f('a/{c,b}').equals(f('a/{b,c}')) === false, 'unresolved branches differ by spelling');

    /* ---- coefficients ---- */
    eq(f('/a').any().toString(), '/a{**}', 'any coefficient');
    eq(f('/a').some().toString(), '/a{+}', 'some coefficient');
    eq(f('/a').maybe().toString(), '/a{?}', 'maybe coefficient');
    eq(f('/a').zero().toString(), '/a{0}', 'zero coefficient');
    eq(f('/a{2}').c().toString(), '2', 'count');
    eq(cInt.of('{1,3}'.slice(1, -1)).toString(), '1,3', 'cInt range');
    eq(cInt.of('*').toString(), '*', 'cInt star');
    eq(cInt.of('+').toString(), '+', 'cInt plus');

    /* ---- misc ---- */
    eq(f('ws://hostB:8555/usr/x').localize().toString(), '/usr/x', 'localize');
    eq(f('ws://peer.local:8555/mtron?clientq=me').pathEncoding().toString(), 'ws/peer/local/8555/mtron', 'pathEncoding');
    eq(f('a/b').name(), 'b', 'name');
    eq(f('http://a.b.c/').domain(), 'b', 'domain');
    eq(f('http://a.b.c/').tldomain(), 'c', 'tldomain');
    eq(f('http://a.b.c/').segments().join('/'), '', 'segments of root');
    eq(f('/a/b/').segmentLength(), 2, 'segmentLength');
    t(f('@a/b').hasAnchor(), 'hasAnchor');
    eq(f('@a/b').stripAnchor().toString(), 'a/b', 'stripAnchor');
    t(f('127.0.0.1').isLoopbackHost() === false && f('//localhost/a').isLoopbackHost(), 'loopback');
    eq(f('').isEmpty(), true, 'empty isEmpty');

});
test('furi — a machine part is a sub-authority (the rows fURITest reads)', () => {
    const wrong = [];
    for (const [furi, normal, host, port, machine, data] of sharedRows('machine-part.csv')) {
        let uri;
        try { uri = f(furi); } catch (error) { wrong.push(furi + ': throws ' + error.message); continue; }
        const got = [uri.toString(), uri.host(), uri.port(), uri.machine().map((label) => '<' + label + '>').join(''), uri.pathString()];
        const want = [normal, host, Number(port), machine || '', data || ''];
        if (JSON.stringify(got) !== JSON.stringify(want)) wrong.push(furi + ': ' + JSON.stringify(got) + ' wanted ' + JSON.stringify(want));
    }
    assert.deepEqual(wrong, []);
});

test('furi — a template inside the brackets is a POLY template (the rows fURITest reads)', () => {
    const wrong = [];
    for (const [furi, entries, templates] of sharedRows('template-bracket.csv')) {
        let uri;
        try { uri = f(furi); } catch (error) { wrong.push(furi + ': throws ' + error.message); continue; }
        const got = [uri.toString(), uri.poly().join(' ; '), (uri.templates() || []).map((t) => t.component + ':' + t.expr).join(' ; ')];
        if (JSON.stringify(got) !== JSON.stringify([furi, entries, templates]))
            wrong.push(furi + ': ' + JSON.stringify(got) + ' wanted ' + JSON.stringify([furi, entries, templates]));
        else if (!f(uri.toString()).equals(uri)) wrong.push(furi + ': does not read back');
    }
    assert.deepEqual(wrong, []);
});

test('furi — a signature\'s template is the signature\'s (the rows fURITest reads)', () => {
    const wrong = [];
    for (const [furi, templates] of sharedRows('signature-template.csv')) {
        let uri;
        try { uri = f(furi); } catch (error) { wrong.push(furi + ': throws ' + error.message); continue; }
        const got = (uri.templates() || []).map((t) => t.component + ':' + t.expr).join(' ; ');
        if (got !== (templates ?? '')) wrong.push(furi + ': ' + JSON.stringify(got) + ' wanted ' + JSON.stringify(templates));
    }
    assert.deepEqual(wrong, []);
});

test('furi — a replaced bracket takes its templates with it (as fURITest reads it)', () => {
    const replaced = f('lst[${x}]').poly(['int']);
    assert.equal(replaced.hasTemplates(), false);
    assert.ok(replaced.equals(f('lst[int]')));
});

test('furi — a built path\'s later hops are written as a first hop is (fURITest builds the same paths)', () => {
    eq(f('//0').path(['', '', '[::1]:0080']).toString(), '//0//[::1]:80');
    eq(f('//0').path(['', '', '[::1]::']).toString(), '//0//[::1]');
    eq(f('//0').path(['', '', '[::1]:0080::a::']).toString(), '//0//[::1]:80::a::');
    eq(f('//0').path(['', '', 'a:b:1::']).toString(), '//0//a:b:1::');
});

test('furi — a machine part is part of the uri\'s identity (the rows fURITest reads)', () => {
    const wrong = [];
    for (const [uri, other, equal, matches, prefix] of sharedRows('machine-identity.csv')) {
        const a = f(uri), b = f(other);
        const got = [a.equals(b), a.test(b), a.hasPrefix(b)];
        const want = [equal === 'true', matches === 'true', prefix === 'true'];
        if (JSON.stringify(got) !== JSON.stringify(want)) wrong.push(uri + ' vs ' + other + ': ' + JSON.stringify(got) + ' wanted ' + JSON.stringify(want));
        if (equal === 'true' && a.hashCode() !== b.hashCode()) wrong.push(uri + ' vs ' + other + ': equal, but hashed apart');
    }
    assert.deepEqual(wrong, []);
});

test('furi — multiplication concatenates ordered poly positions without expanding coefficients', () => {
    for (const [left, right, expected] of [
        ['/b[y]', '/a[x]', '/b/a[y,x]'],
        ['[y]', '[x]', '[y,x]'],
        ['[x]', '/a', '/a[x]'],
        ['a', 'b[x]', 'a/b[x]'],
        ['a[x]', 'b[x]', 'a/b[x,x]'],
        ['a[{2}x{3}]', 'b[{y,z},w{0,3}]', 'a/b[{2}x{3},{y,z},w{0,3}]']
    ]) assert.equal(f(left).mult(f(right)).toString(), expected);
});

test('furi — a product must not drop a branch’s own poly positions', () => {
    for (const sum of [f('{a[x],b[y]}'), f('{a[x],b}[x]')]) {
        assert.throws(() => sum.mult(f('c[z]')), /distinct poly positions/);
        assert.throws(() => f('c[z]').mult(sum), /distinct poly positions/);
        assert.equal(f('').mult(sum).toString(), sum.toString());
    }
    assert.equal(f('{a,b}[x]').mult(f('c[z]')).toString(), '{a,b}/c[x,z]');
});

test('furi — a machine part on the right joins the location (the rows fURITest reads)', () => {
    const wrong = [];
    for (const [uri, other, product] of sharedRows('machine-product.csv')) {
        let joined;
        try { joined = f(uri).mult(f(other)); } catch (error) { wrong.push(uri + ' * ' + other + ': throws ' + error.message); continue; }
        const want = f(product);
        if (joined.toString() !== product || !joined.equals(want)) wrong.push(uri + ' * ' + other + ': ' + joined + ' wanted ' + product);
        else if (joined.hashCode() !== want.hashCode()) wrong.push(uri + ' * ' + other + ': equal, but hashed apart');
    }
    assert.deepEqual(wrong, []);
});

test('furi — an empty authority is an authority (the rows fURITest reads)', () => {
    const wrong = [];
    for (const [furi, host, path, printed] of sharedRows('empty-authority.csv')) {
        const uri = f(furi);
        const got = [uri.host(), uri.hasHost(), uri.pathString(), uri.toString(), uri.equals(f(printed))];
        const want = [host, host != null && host !== '', path, printed, true];
        if (JSON.stringify(got) !== JSON.stringify(want)) wrong.push(furi + ': ' + JSON.stringify(got) + ' wanted ' + JSON.stringify(want));
    }
    assert.deepEqual(wrong, []);
});

test('furi — an empty authority under the operations (fURITest.anEmptyAuthorityUnderTheOperations)', () => {
    assert.equal(f('file://').extend('a').toString(), 'file:///a', 'a lost root would print file://a, a named host');
    assert.equal(f('file:///a').prepend('x').toString(), 'file:///x/a');
    assert.ok(f('file:///a/b/c').localize().equals(f('/a/b/c')), 'it localizes to its path');
    assert.ok(f('file:///a').scheme(null).equals(f('/a')), 'it has no spelling without its scheme');
    assert.ok(f('fs:///etc/hosts').test(f('fs:#')), 'an empty authority matches a pattern with no host');
    assert.ok(f('file:///a').test(f('file:#')), 'an empty authority matches a pattern with no host');
    assert.ok(!f('file://box/a').test(f('file:#')), 'a named host does not');
    assert.equal(f('file:///a/b/c').host('box').toString(), 'file://box/a/b/c');
    assert.equal(f('').scheme('ws').port(8555).port(), -1, 'a port needs a host');
});

test('furi — an IPv6 host keeps its zone (fURITest.testAuthority)', () => {
    /* a zone's % cannot ride in a shared row, which sharedRows splits on % */
    const uri = f('ws://[fe80::1%25eth0]:8555/x');
    assert.deepEqual([uri.host(), uri.port(), uri.pathString()], ['[fe80::1%25eth0]', 8555, '/x']);
});

test('furi — a point after a host is the uri\'s point, as the Java FURI_PATTERN\'s HOST_NAME reads it', () => {
    /* Marko, 2026-12-11: //ginger{2} is "same as a data path", a/b{2}; fURITest.testAPointAfterAHostIsTheUrisPoint */
    const got = ['//ginger{2}', '//ginger{2,5}', '//{ginger,chibi}{2}', '//ginger{2}?x=1', '//{2}east/data', '//{1,2}',
        '//{1,2}{3}'].map((text) => [f(text).host(), f(text).p().toString()]);
    assert.deepEqual(got, [['ginger', '2'], ['ginger', '2,5'], ['{ginger,chibi}', '2'], ['ginger', '2'], ['{2}east', '1'],
        ['{1,2}', '1'], ['{1,2}', '3']]);
    /* built through the printer, as fURITest.testAPointedHostReadsBackAsItPrints builds it */
    for (const [text, point] of [['//ginger', 2], ['//{ginger,chibi}', 2], ['//ginger:8555', 3], ['//{1,2}', 3]]) {
        const pointed = f(text).p(cInt.of(point));
        assert.ok(f(pointed.toString()).equals(pointed), pointed.toString() + ' reads back as it prints');
    }
});

test('furi — the data absorbs at its root, as the Java fURITest.testTheDataAbsorbsAtItsRoot', () => {
    for (const [text, other, one] of [['/..', '/', true], ['/a/../..', '/', true], ['/sys/../../sys/log', '/sys/log', true],
        ['/../a', '/a', true], ['/../a', 'a', false], ['a/../..', '..', true], ['../a', 'a', false]])
        assert.equal(f(text).equals(f(other)), one, text + ' against ' + other);
});

test('furi — a host is a name, a branch of names, or a name its point leads, as the Java fURI.Helper.validateHost', () => {
    /* fURITest.testAHostIsANameABranchOfNamesOrANameItsPointLeads */
    for (const text of ['//ginger{2}', '//{a,b}/x', '//{{2}0,1}/a', '//east//{1,2}/x', '//{2}east/data'])
        assert.doesNotThrow(() => f(text), text);
    for (const [text, host] of [['//peer{a,b}/data', 'peer{a,b}'], ['//ginger{a}', 'ginger{a}'], ['//{a,b}x/y', '{a,b}x'],
        ['//east//peer{a,b}/x', 'peer{a,b}'], ['//{peer{a,b},c}/x', 'peer{a,b}'], ['//{2}a{b}/x', '{2}a{b}'],
        ['//ginger{2}/data', 'ginger{2}']])
        assert.throws(() => f(text), (error) => error.message.startsWith(host + ' names no host'), text);
});

test('furi — a template\'s brace after :: is its point, as the Java FURI_TEMPLATE_PATTERN reads it', () => {
    /* Java's answer from a test VM: the path ::a:: at point 2 (its printed form drops the point, so no row reads back) */
    const uri = f('//${h}::a::{2}');
    assert.deepEqual([uri.host(), uri.pathString(), uri.p().toString()], ['${h}', '::a::', '2']);
});

test('furi — the crossroads folds a location when it is read (the rows fURITest reads)', () => {
    const wrong = [];
    for (const [uri, normal] of [...sharedRows('crossroads.csv'), ...sharedRows('machine-distribution.csv')]) {
        let folded;
        try { folded = f(uri); } catch (error) { wrong.push(uri + ': throws ' + error.message); continue; }
        if (folded.toString() !== normal || !folded.equals(f(normal))) wrong.push(uri + ': ' + folded + ' wanted ' + normal);
    }
    assert.deepEqual(wrong, []);
});

test('furi — what no location spells is refused (the rows fURITest reads)', () => {
    /* each refusal names its rule, so an error the parse never meant to raise (a TypeError) is no refusal */
    const rules = /an empty machine label|is no machine label|keeps no variable|goes back past|moves a machine below here|puts a variable right after a host|gives a later hop a variable|a poly closes the uri/;
    const read = [];
    for (const [uri] of sharedRows('machine-refusal.csv')) {
        try { read.push(uri + ' reads as ' + f(uri)); } catch (refused) {
            if (refused.constructor !== Error || !rules.test(refused.message)) read.push(uri + ' fails as ' + refused);
        }
    }
    assert.deepEqual(read, []);
});

test('furi — a branch the dots distribute over two uris is a sum only the Java port builds', () => {
    /* fURITest.testAMachineBranchDistributesOverTheDotsThatMeetIt reads these as sums of uris, which this port has no
       sum to build; the terms that land on one uri add their points (machine-distribution.csv) */
    for (const uri of ['::a::{b::c,d}::..', '::a::{,..}/x', '::a::{{..,c},d}::'])
        assert.throws(() => f(uri), /distributes into a sum of uris, which only the Java port builds/, uri);
});

test('furi — a hop on the right switches machines, a product only the Java port carries (fURITest.testMult)', () => {
    for (const [uri, other] of [['a', '//1'], ['::a::', '//1/x'], ['//0', '//1::b::/x'], ['/x', '::b:://1']])
        assert.throws(() => f(uri).mult(f(other)), /a hop on the right switches machines/, uri + ' times ' + other);
    assert.equal(f('').mult(f('//1')).toString(), '//1', 'the empty uri is the unit');
    /* against a machine part the Java port multiplies a sum term by term when a term carries its own root
       (AbstractfURI.mult); this port has no sum of uris to build */
    for (const uri of ['{/0,/1}', '{/a,b}'])
        assert.throws(() => f(uri).mult(f('::c::')), /a sum of rooted terms times a machine part/,
            uri + ' times ::c::');
});

test('furi — a host branch whose members are routes is a sum of uris, which only the Java port builds', () => {
    /* fURITest.testAHostBranchOfRoutesIsASumOfRoutes reads these as sums of routes; a brace of names stays a host's */
    for (const uri of ['//{earth//moon,mars//{phobos,deimos}}/radius', '//{a//b,c}', 'ws://{a//b,c}/x', '//{{2}a//b,c}/x'])
        assert.throws(() => f(uri), /is a host branch of routes, a sum of uris, which only the Java port builds/, uri);
    for (const uri of ['//{earth,mars}//moon', '//{a,b}/x', '//east//{1,2}/x', 'a//{b,c}'])
        assert.equal(f(uri).toString(), uri, uri);
});

test('furi — a walk past a later hop\'s root is refused, as a route spells no anti-machine (fURITest)', () => {
    for (const [uri, other] of [['//0//1', '::..'], ['::a:://1', '::..::..']])
        assert.throws(() => f(uri).mult(f(other)), /steps past a later hop's root/, uri + ' times ' + other);
    assert.equal(f('//0//1::a::').mult(f('::..')).toString(), '//0//1', 'a walk within the last stop\'s machine');
});

test('furi — a sum the Java port multiplies term by term is a sum of uris, a product this port refuses', () => {
    /* UriTest.testTheEmptyUriIsTheUnitInABranchToo: the unit times c is c, so {,b} times c is c + b/c, which this port
       has no sum to build; the products the text already spells right are answered as before */
    for (const [uri, other] of [['{,b}', 'c'], ['::a::/{,b}', 'c'], ['{/,a}', 'c'], ['{a/,b}', 'c'], ['{,b}', '::m:::c']])
        assert.throws(() => f(uri).mult(f(other)), /a sum holding the unit is multiplied term by term/,
            uri + ' times ' + other);
    /* UriTest.testTheZeroIsTheUriOfAHole: a sum on the right whose terms have a root, an authority or a machine part of
       their own is multiplied term by term (z times {/x,y} is z/{x,y}, never the hop z//x), the unit among the rooted
       (testTheEmptyUriIsTheUnitInABranchToo: c times {,b} is c{,/b}), and so is one on the left whose terms have an
       authority or a machine part of their own, each term's machine stacked with the other's. Refused even where the
       text writes the same terms, which the Java sum may write otherwise (z times {/a,/a/b} is z/a{,/b} there); the sums
       both ports extend are machine-product.csv's */
    for (const [uri, other] of [['z', '{/x,y}'], ['z', '{http://g/x,y}'], ['c', '{,b}'], ['z', '{/a,/a/b}'],
        ['::a:::x', '{::a:::y,::b:::z}'], ['x', '{::m:::y,x}'], ['z', '::{b,a}::']])
        assert.throws(() => f(uri).mult(f(other)),
            /a sum on the right whose terms have a root, an authority, or a machine part of their own, is multiplied term by term/,
            uri + ' times ' + other);
    for (const [uri, other] of [['{::a:::y,::b:::z}', '::a:::x'], ['{::m:::y,x}', 'z'], ['{//g/x,y}', 'c'], ['//h/{b,a}', 'c']])
        assert.throws(() => f(uri).mult(f(other)), /a sum whose terms have an authority, or a machine part of their own,/,
            uri + ' times ' + other);
    /* such a sum reads as its terms, each with its own location: a brace opens no scheme, as the Java grammar's (?!\{) */
    assert.deepEqual(['{::a:::y,::b:::z}', '{http://g/x,y}', '{/x,::m:::y}'].map((uri) => f(uri).branches().map(String)),
        [['::a:::y', '::b:::z'], ['http://g/x', 'y'], ['/x', '::m:::y']]);
    for (const [uri, other, product] of [['{,b}', '/c', '{,b}/c'], ['{,a}', '::b::', '::b:::{,a}'],
        ['{,b}', '::m::/c', '::m:::{,b}/c'], ['{,b}/', 'c', '{,b}/c'], ['a{,/b}', 'c', 'a{,/b}/c'], ['{b,a}', 'c', '{b,a}/c'],
        ['{,b}', '?x=1', '{,b}?x=1']])
        assert.equal(f(uri).mult(f(other)).toString(), product, uri + ' times ' + other);
    /* a segment's open span is no branch (Singleton.openSpan), so no sum is refused on it: UriTest asserts the Java value
       grammar's <z>.mult(</a/x{*}/b>) is z/a/x{*}/b, while its address grammar reads no open span inside a path */
    assert.equal(f('z').mult(f('/a/x{*}/b')).toString(), 'z/a/x{*}/b', 'z times /a/x{*}/b');
});

test('furi — a location keeps its machine part through every data operation', () => {
    assert.equal(f('::a::b::').extend('x').toString(), '::a::b::/x', 'a machine\'s data is absolute');
    assert.equal(f('::a::proc').extend('fail').toString(), '::a::proc/fail', 'a part\'s too, built absolute, never refused');
    assert.equal(f('::a:::c').extend('d').toString(), '::a:::c/d', 'a variable stays relative');
    assert.equal(f('//0::a::/x/y').retract(1).toString(), '//0::a::/x');
    assert.equal(f('::a::/x/y').retract(2).toString(), '::a::', 'all the data gone, the machine stays');
    assert.equal(f('::a::/x/y').name(), 'y');
    assert.deepEqual(f('::a::/x/y').segments(), ['x', 'y'], 'segments are the data');
    assert.equal(f('//0::a::/x').localize().toString(), '::a::/x', 'localize drops the host, not the machine');
    assert.equal(f('::a::b::/x').q('docq', '').toString(), '::a::b::/x?docq');
    assert.equal(f('/x').machine(['', 'a', '']).toString(), '::a::/x', 'the builder');
    assert.equal(f('::a::b::/x').machine([]).toString(), '/x');
});

test('furi — a machine part that breaks the rule is refused, not misread', () => {
    assert.throws(() => f('/x').machine(['a', 'b']), /hangs from the root \(::\) or from here \(~::\)/);
    assert.throws(() => f('::a:c'), /the part ::a keeps no variable/, 'a variable hangs from a machine (::a:::c), never a part');
    assert.throws(() => f('fs:README').machine(['', 'a', '']), /a scheme with no authority takes no machine part/);
    assert.throws(() => f('::a::::b'), /an empty machine label/);
});

test('furi — writing the count floats it into the point (the rows fURITest reads)', () => {
    /* every zero equals every zero, so the written uri is compared too: only it tells {1,2}/a/b{0} from /a/b{0} */
    const wrong = [];
    for (const [uri, count, expected] of sharedRows('count-write.csv')) {
        const written = f(uri).c(cInt.of(count));
        if (!written.equals(f(expected)) || !written.c().equals(f(expected).c()) || written.toString() !== expected)
            wrong.push(uri + ' at ' + count + ': ' + written + ' wanted ' + expected);
    }
    assert.deepEqual(wrong, []);
});

test('furi — the query reads and writes as the Java q overloads do', () => {
    assert.equal(f('/a?k=v').q('k'), 'v', 'a key alone reads its value');
    assert.equal(f('/a?k=v').q('x'), null, 'an absent key reads null');
    assert.equal(f('/a?k=v').q(f('k')), 'v', 'a key may be a uri');
    assert.equal(f('/a').q('k', 'v').toString(), '/a?k=v', 'a key and a value write the key');
    assert.equal(f('/a').q(new Map([['k', 'v']])).toString(), '/a?k=v', 'a map writes the query');
    assert.equal(f('/a?k=v').addQ('docq').toString(), '/a?k=v&docq', 'a key alone is added bare');
    assert.equal(f('/a?k=v').addQ(new Map([['j', '1']])).toString(), '/a?k=v&j=1', 'a map is added entry by entry');
    assert.equal(f('/a?k=v').addQ({}).toString(), '/a?k=v', 'an empty map adds nothing');
    assert.equal(f('/a?k=v').removeQ(f('k')).toString(), '/a', 'a key to remove may be a uri');
    assert.equal(f('a/b').extend(f('c?x=1')).toString(), 'a/b/c?x=1', 'a uri extends by its path and its query');
    assert.equal(f('/a?n=3').qValue('n', Number), 3);
    assert.equal(f('/a?t=/x/y').qValue('t', fURI).segmentLength(), 2);
});

test('furi — the argument types read and write as the Java args overloads do', () => {
    assert.deepEqual(f('inst[int,rec]').args().map(String), ['int', 'rec']);
    assert.deepEqual(f('inst').args(), [], 'no key, no arguments');
    assert.deepEqual(f('inst[,]').args(), [], 'an empty bracket declares none');
    assert.ok(f('inst[,]').hasArgs() && !f('inst').hasArgs(), 'and hasArgs tells them apart');
    assert.equal(f('inst').args([f('int'), f('lst[int,str]')]).toString(), 'inst[int,lst[int,str]]');
    assert.equal(f('inst').args(f('int'), f('rec')).toString(), 'inst[int,rec]', 'the types alone set them too');
    assert.equal(f('inst[int]').args([]).toString(), 'inst[,]', 'an empty list declares zero slots');
    /* the body splits on its top-level commas: a poly's and a coefficient's stay in their element */
    assert.deepEqual(f('inst[lst[int,str],A{2,3},rec]').args().map(String), ['lst[int,str]', 'A{2,3}', 'rec']);
});

test('furi — a path text is cut as the Java Helper.split cuts it', () => {
    assert.deepEqual(fURI.Helper.split('a/{b/c,d}/e'), ['a', '{b/c,d}', 'e'], 'a branch of sub-paths is one segment');
    assert.deepEqual(fURI.Helper.split('a/b/'), ['a', 'b'], 'trailing empty segments drop');
    assert.deepEqual(fURI.Helper.split('/a'), ['', 'a'], 'a leading one stays: the root');
    assert.deepEqual(fURI.Helper.split(''), [''], 'no / is the text itself');
    assert.deepEqual(fURI.Helper.split('/'), [], 'the root alone is no segment');
    assert.deepEqual(f('a').extend('{b/c,d}').path(), ['a', '{b/c,d}']);
    assert.equal(f('a/b/c').retract('a/b/').toString(), 'a', 'a retract counts the segments split counts');
    assert.equal(f('a/b').prepend('x/').toString(), 'x/a/b');
    assert.deepEqual(f('/x').path('a/{b/c,d}').path(), ['a', '{b/c,d}']);
});

test('furi — every zero is the one zero, as the Java AbstractfURI.equals', () => {
    assert.ok(f('a{0}').equals(f('b{0}')));
    assert.ok(f('/x/y{0}').equals(f('<>').p(cInt.ZERO())));
    assert.equal(f('a{0}').hashCode(), f('b{0}').hashCode(), 'every zero hashes alike');
    assert.ok(!f('a{0}').equals(f('a')));
});

test('furi — a host\'s subdomain (the rows fURITest reads)', () => {
    for (const [uri, subdomain] of sharedRows('subdomain.csv'))
        assert.equal(f(uri).subdomain(), subdomain, uri);
});

test('furi — an authority written over another replaces it (the rows fURITest reads)', () => {
    for (const [uri, authority, written] of sharedRows('authority.csv')) {
        assert.ok(f(uri).authority(authority).equals(f(written)), uri + ' at ' + authority);
        assert.equal(f(uri).authority(authority).toString(), written, uri + ' at ' + authority);
    }
    /* a port is its digits, as Integer.parseInt reads them */
    for (const authority of ['h:port', 'h:', 'h: 80', 'h:0x10', 'h:1e3'])
        assert.throws(() => f('/x').authority(authority), /no port in the authority/, authority);
    assert.equal(f('::a::/x').machine(null).toString(), '/x', 'a null machine part removes it, as machine((List) null)');
});

test('furi — a uri is its location and its data (the rows fURITest reads)', () => {
    for (const [uri, location, data] of sharedRows('location-and-data.csv')) {
        const written = f(uri);
        assert.equal(written.location().toString(), location, uri);
        assert.ok(written.location().equals(f(location)), uri + ': the location compared as a uri');
        assert.equal(written.location(null).toString(), data, uri);
        assert.ok(written.location(null).equals(f(data)), uri + ': the data compared as a uri');
        assert.ok(written.equals(written.location(null).location(written.location())), uri);
        assert.equal(String(written.location(null).location(written.location())), String(written), uri + ': the round trip as text');
    }
});

test('furi — data is written at a location, the location taken whole (the rows fURITest reads)', () => {
    for (const [uri, location, located] of sharedRows('data-at-a-location.csv')) {
        assert.ok(f(uri).location(f(location)).equals(f(located)), uri + ' at ' + location);
        assert.equal(f(uri).location(f(location)).toString(), located, uri + ' at ' + location);
    }
});

test('furi — a loopback host is one socket under many names, the wildcard\'s among them', () => {
    for (const host of ['127.0.0.1', '[::1]', '[::]', '0.0.0.0'])
        assert.equal(f('ws://' + host + ':8555/mtron').pathEncoding().toString(), 'ws/localhost/8555/mtron', host);
});

test('furi — a coefficient reads its bounds as the Java cInt does', () => {
    const range = cInt.of('2,5');
    assert.deepEqual([range.min(), range.max(), range.minName(), range.maxName()], [2, 5, null, null]);
    assert.deepEqual([cInt.of('a,b').minName(), cInt.of('a,b').maxName(), cInt.of('a,b').min()], ['a', 'b', null]);
    assert.equal(cInt.of('3,').toString(), '3,', 'an open maximum');
    assert.equal(cInt.of(',5').toString(), ',5', 'an open minimum');
    assert.ok(cInt.ANY().isExact() && !cInt.MAYBE().isExact() && cInt.MAYBE().isRange(), 'exact reads the bounds as one');
    assert.ok(!cInt.of('a').isAny(), 'a variable is no shorthand');
    /* the inverse of the interval product (the Java cInt.div's javadoc) */
    assert.equal(cInt.of('4,9').div(cInt.of('-3,-2')).toString(), '-3,-2');
    assert.equal(cInt.of(8).div(cInt.of(2)).toString(), '4');
    assert.throws(() => cInt.of(1).div(cInt.ZERO()), /a zero has no inverse/);
});

test('furi — an address localizes as its authority\'s owner writes it (the Java fURI.localize javadoc)', () => {
    for (const [uri, local, scheme] of [['//0//1/data/g', '//1/data/g', null], ['//0::a:://1/x', '::a:://1/x', null],
        ['//host:::fs:README.txt', ':::fs:README.txt', null], ['//1::a::b:::x', '::a::b:::x', null],
        ['ws://hostB:8555/usr/x', '/usr/x', null]]) {
        const localized = f(uri).localize();
        assert.deepEqual([localized.toString(), localized.scheme()], [local, scheme], uri);
    }
    /* A PREFIX PATH IS RETIRED (ruling 23): the refusal names the relative uri it is written as */
    for (const [uri, relative] of [['//host//fs:README.txt', '//host:::fs:README.txt'],
        ['//host//g:V/1?hop=0', '//host:::g:V/1?hop=0'], ['//1//g:V', '//1:::g:V'], ['//host//fs:/a/b', '//host:::fs:/a/b']])
        assert.throws(() => f(uri).localize(), {message: 'a prefix path is retired: ' + uri + ' is written ' + relative}, uri);
    /* relative data at a route's later hop is refused, as the product refuses it */
    for (const uri of ['x/y', 'fs:a'])
        assert.throws(() => f(uri).location(f('//0//1')),
            {message: uri + ' at //0//1 gives a later hop a variable, which waits for the variables of §8'}, uri);
});

test('furi — a signature may name a structural slot', () => {
    assert.throws(() => f('lst[lst[str]]'));
    assert.equal(f('/m/inst').extend(f('from[/m/uri]')).toString(), '/m/inst/from[/m/uri]');
    assert.equal(f('/m/inst/type[/m/lst[/m/int]]').toString(), '/m/inst/type[/m/lst[/m/int]]');
});
