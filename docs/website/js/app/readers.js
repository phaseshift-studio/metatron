/* THE ONE FORMAT (Marko, 2026-12-15): a machine's data is read over one session that answers
   application/x-mtron+json, decoded into the objs the parser builds and named as the machine names them (its
   ::mem/redirect). A read that wants another format asks the machine for it at the address (?mimeq=). Every read
   states the tab's place. */
import { f } from '../sdk/furi.js';
import { Session, codecUrl } from '../sdk/mtron-session.js';
import { fromJSON, noobj, redirectOf } from '../sdk/mtron-obj.js';
import { angleQuoted, deref, plain, write } from '../sdk/obj_mtron_serializer.js';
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

/* an answer's text, decoded: the obj it is, named as the machine names it; an answer that is no JSON (a dropped
   socket's) is noobj */
function decoded(text, redirect) {
    try {
        return fromJSON(JSON.parse(text), redirect);
    } catch (ignored) {
        return noobj;
    }
}

/* THE MACHINE'S NAMES, read once per machine: its *<::mem/redirect> (name => home), as the function that names an id
   the way the machine writes it (redirectOf). A machine that answers none names nothing: an id is written as it is */
export function namesOn(instance) {
    if (!instance.names)
        instance.names = readerFor(instance.readers, instance.wsBase).session.request(deref("::mem/redirect"))
            .then((text) => redirectOf(decoded(text)), () => (id) => id);
    return instance.names;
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
export function answerTextOn(instance, text) {
    try {
        JSON.parse(text);
    } catch (ignored) {
        return Promise.resolve(text);
    }
    return decodeOn(instance, text).then((obj) => layOutOn(instance, obj));
}

/* ONE EXPRESSION on a pool's session, framed at the tab's place, answered as the obj */
export async function answerOn(instance, expr, pool, timeoutMs) {
    const redirect = await namesOn(instance);
    const text = await readerFor(pool || instance.readers, instance.wsBase).session.request(framed(instance, expr), timeoutMs);
    return decoded(text, redirect);
}

/* an address read as a format: the obj itself (application/x-mtron+json), its JSON shapes (application/json), or the
   text the machine renders it as at the address (?mimeq=, any other format) */
function readOf(mime, vid) {
    return mime === MTRON_JSON || mime === JSON_MIME ? deref(vid) : deref(f(String(vid)).q("mimeq", mime));
}

function valueAs(mime, obj) {
    if (mime === MTRON_JSON) return obj;
    if (mime === JSON_MIME) return plain(obj);
    return obj.isStr() ? obj.js : write(obj);
}

/* one instance's data, read as a format and cached per place: a `~` address reads differently at another frame */
export function readAsOn(instance, mime, vid) {
    const reader = readerFor(instance.readers, instance.wsBase);
    const request = readOf(mime, vid);
    const key = mime + " " + framed(instance, request);
    if (reader.cache.has(key)) return Promise.resolve(reader.cache.get(key));
    return answerOn(instance, request).then((obj) => {
        const value = valueAs(mime, obj);
        reader.cache.set(key, value);
        return value;
    });
}

/* the same read, never answered from the cache: for a value that changes (the session's page) */
export function readFreshOn(instance, mime, vid) {
    return answerOn(instance, readOf(mime, vid)).then((obj) => valueAs(mime, obj));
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
    return answerOn(instance, expr).then(plain);
}

/* the console's framing over the data session, answered as the x-mtron+json text the panels decode themselves */
export function evaluateDataOn(instance, expr) {
    return readerFor(instance.readers, instance.wsBase).session.request(framed(instance, expr));
}

/* evaluate one expression, answered as its x-mtron text — the machine's spelling of the obj, units and vids kept,
   which the stats strip and the panels parse. a BACKGROUND read passes its own pool: its queue is separate, so a
   panel's probes (several reads deep) never hold the page's polls behind them. A CALL THAT RUNS FOR MINUTES ASKS FOR
   ITS OWN WAIT — a chat answers when the model is done, and 0 means no timer at all; every other read keeps the 15 s
   ceiling. a machine that does not answer (a timeout, a dropped socket) answers "" at once, so one aborted sys_stat()
   never stalls the reads queued behind it. */
export function evalMtronOn(instance, expr, pool, timeoutMs) {
    return answerOn(instance, expr, pool, timeoutMs).then((obj) => write(obj)).catch(() => "");
}
