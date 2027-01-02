/* THE ONE FORMAT (Marko, 2026-12-15): a machine's data is read over one session that answers
   application/x-mtron+json, decoded into the objs the parser builds and named as the machine names them (its
   ::instset/redirect). A read that wants another format asks the machine for it at the address (?mimeq=). Every read
   states the tab's place. */
import { f } from '../sdk/furi.js';
import { Session, codecUrl } from '../sdk/mtron-session.js';
import { fromJSON, noobj, redirectOf } from '../sdk/mtron-obj.js';
import { PLAIN_FORM, angleQuoted, deref, plain, write } from '../sdk/obj_mtron_serializer.js';
import { prettyPrint } from '../sdk/obj_mtron_ui_serializer.js';
import { localBase } from './config.js';

const MTRON = "application/x-mtron";
const MTRON_JSON = "application/x-mtron+json";
const JSON_MIME = "application/json";

/* the reader pool a panel's background probes use: one per instance, so their reads
   run beside the page's rather than in front of them */
export function apartReaders(instance, lane) {
    if (!instance.readersApart) instance.readersApart = [new Map(), new Map(), new Map(), new Map()];
    return instance.readersApart[Number(lane || 0) % instance.readersApart.length];
}

/* the local pool serves only the roster */
export const localReaders = new Map();

/* a pool's session and its cache: one session, answering x-mtron+json, dialed on first use */
export function readerFor(pool, base) {
    let reader = pool.get(MTRON_JSON);
    if (!reader) {
        reader = {session: new Session(codecUrl(base, MTRON, MTRON_JSON)), cache: new Map()};
        pool.set(MTRON_JSON, reader);
    }
    return reader;
}

/* EVERY READ STANDS WHERE THE TAB STANDS. a session keeps the machine its last frame ended in, so a read states the
   tab's place (the console's frame, the root while it has none) rather than trusting where its reader was left */
export function framed(instance, expr) {
    return (instance.console ? instance.console.framePrefix() : "move(" + angleQuoted("::") + ")..") + String(expr);
}

/* THE MACHINE'S NAMES AS THE PAGE ASKS FOR THEM (src/test/resources/portal/names.csv): the table, and its version,
   which every write to the table moves */
export const NAMES = deref("::instset/redirect");
export const NAMES_VERSION = deref("::instset/redirect_version");

/* an answer's text as the json it is, or undefined for a text that is no JSON (a refusal, a dropped socket's error):
   JSON.parse never answers undefined, and null is the json of noobj */
function jsonOf(text) {
    try {
        return JSON.parse(text);
    } catch (ignored) {
        return undefined;
    }
}

/* AN ANSWER'S TEXT, DECODED: the obj it is, named as the machine names it. A text that is no JSON is no obj (noobj);
   JSON the decoder cannot read throws, as a fault of the decoder does */
function decoded(text, redirect) {
    const json = jsonOf(text);
    return json === undefined ? noobj : fromJSON(json, redirect);
}

/* THE MACHINE'S NAMES, read once per machine: its *<::instset/redirect> (name => home), as the function that names an id
   the way the machine writes it (redirectOf), with the table's version, asked FIRST: a name written between the two
   reads leaves an older version on a newer table, which is read again, never a newer version on an older table. A
   read that fails, or a table the page cannot read, is not kept, so the next one asks again; until then an id is
   written as it is */
export function namesOn(instance) {
    if (!instance.names) {
        const session = readerFor(instance.readers, instance.wsBase).session;
        instance.names = session.request(NAMES_VERSION)
            .then(async (asked) => {
                const redirect = redirectOf(decoded(await session.request(NAMES)));
                const version = decoded(asked);
                redirect.version = version.isInt() ? version.js : null;
                return redirect;
            })
            .catch(() => {
                instance.names = null;
                return (id) => id;
            });
    }
    return instance.names;
}

/* AN IMPORT REGISTERS NAMES, AND A NAME IS RE-POINTED BY A WRITE: after the console has evaluated, the machine is asked
   its table's version, and the names are read again when it is not the version the page read them at. A machine that
   answers no version (one built before it) keeps the names it was read with */
export async function renamedOn(instance) {
    if (!instance.names) return;
    const names = await instance.names;
    const version = decoded(await readerFor(instance.readers, instance.wsBase).session.request(NAMES_VERSION));
    if (version.isInt() && version.js !== names.version) instance.names = null;
}

/* a frame the machine sent in x-mtron+json, read as the obj it is and named as the machine names it */
export function decodeOn(instance, text) {
    return namesOn(instance).then((redirect) => decoded(text, redirect));
}

/* THE TEXT A PERSON READS, laid out in the page from the obj (Marko, 2026-12-15): as the machine prettyPrints it,
   named as the machine names it */
export function layOutOn(instance, obj) {
    return namesOn(instance).then((redirect) => prettyPrint(obj, redirect));
}

/* an answer the machine sent in x-mtron+json, as the text a person reads; an answer that is no JSON (a refusal, a
   socket's own error) is shown as it came */
export function replyTextOn(instance, text) {
    const json = jsonOf(text);
    if (json === undefined) return Promise.resolve(text);
    return namesOn(instance).then((redirect) => prettyPrint(fromJSON(json, redirect), redirect));
}

/* ONE EXPRESSION on a pool's session, framed at the tab's place, answered as the obj */
export async function replyOn(instance, expr, pool, timeoutMs) {
    const redirect = await namesOn(instance);
    const text = await readerFor(pool || instance.readers, instance.wsBase).session.request(framed(instance, expr), timeoutMs);
    return decoded(text, redirect);
}

/* an address read as a format: the obj itself (application/x-mtron+json), its JSON shapes (application/json), or the
   text the machine renders it as at the address (?mimeq=, any other format): a str, or the bytes the machine sends
   for a format it does not count as text (MIME.isText), read as UTF-8 */
function readOf(mime, vid) {
    return mime === MTRON_JSON || mime === JSON_MIME ? deref(vid) : deref(f(String(vid)).q("mimeq", mime));
}

function valueAs(mime, obj) {
    if (mime === MTRON_JSON) return obj;
    if (mime === JSON_MIME) return plain(obj);
    if (obj.isBytes()) return new TextDecoder().decode(obj.js);
    return obj.isStr() ? obj.js : write(obj);
}

/* one instance's data, read as a format and cached per place: a `~` address reads differently at another frame */
export function readAsOn(instance, mime, vid) {
    const reader = readerFor(instance.readers, instance.wsBase);
    const request = readOf(mime, vid);
    const key = mime + " " + framed(instance, request);
    if (reader.cache.has(key)) return Promise.resolve(reader.cache.get(key));
    return replyOn(instance, request).then((obj) => {
        const value = valueAs(mime, obj);
        reader.cache.set(key, value);
        return value;
    });
}

/* the same read, never answered from the cache: for a value that changes (the session's page) */
export function readFreshOn(instance, mime, vid) {
    return replyOn(instance, readOf(mime, vid)).then((obj) => valueAs(mime, obj));
}

/* the page's own machine, which the roster is read from: an absolute read, asked again every time (a cached roster
   never showed a machine that joined after the first read) */
export function localRead(mime, vid) {
    return readerFor(localReaders, localBase).session.request(readOf(mime, vid)).then((text) => valueAs(mime, decoded(text)));
}

export function readJsonOn(instance, vid) {
    return readAsOn(instance, JSON_MIME, vid);
}

/* the text a person reads of an address: its obj, laid out in the page */
export function readPrettyOn(instance, vid, fresh) {
    return (fresh ? readFreshOn : readAsOn)(instance, MTRON_JSON, vid).then((obj) => layOutOn(instance, obj));
}

/* evaluate an arbitrary expression, answered as JSON shapes — a panel that needs a projection (a tree, a count)
   instead of one object's value */
export function evalJsonOn(instance, expr) {
    return replyOn(instance, expr).then(plain);
}

/* the console's framing over the data session, answered as the x-mtron+json text the panels decode themselves */
export function evaluateDataOn(instance, expr) {
    return readerFor(instance.readers, instance.wsBase).session.request(framed(instance, expr));
}

/* evaluate one expression, answered as its x-mtron text — the obj the machine answered, spelled as the machine's x-mtron
   spells it (PLAIN_FORM: a lambda's body and a built obj's Java members left out; rows.csv holds the page's writer to
   the machine's), units and vids kept, which the stats strip and the panels parse. a BACKGROUND read passes its own pool: its queue is separate, so a
   panel's probes (several reads deep) never hold the page's polls behind them. A CALL THAT RUNS FOR MINUTES ASKS FOR
   ITS OWN WAIT — a chat answers when the model is done, and 0 means no timer at all; every other read keeps the 15 s
   ceiling. a machine that does not answer (a timeout, a dropped socket) answers "" at once, so one aborted sys_stat()
   never stalls the reads queued behind it. */
export function evalMtronOn(instance, expr, pool, timeoutMs) {
    return replyOn(instance, expr, pool, timeoutMs).then((obj) => write(obj, PLAIN_FORM)).catch(() => "");
}
