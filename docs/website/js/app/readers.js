/* the sessions a machine's data is read over, one per output codec; every read states the tab's place */
import { Session, codecUrl } from '../sdk/mtron-session.js';
import { angleQuoted, deref } from '../sdk/obj_mtron_serializer.js';
import { localBase } from './config.js';

/* the reader pool a panel's background probes use: one per instance, so their reads
   run beside the page's rather than in front of them */
export function apartReaders(instance, lane) {
    if (!instance.readersApart) instance.readersApart = [new Map(), new Map(), new Map(), new Map()];
    return instance.readersApart[Number(lane || 0) % instance.readersApart.length];
}

/* readers: one session per output codec. x-mtron is the machine form, x-mtron-ui the
   human form (clipped), json the structure. each keeps its own queue and cache —
   per instance, so one cache per machine; the local pool serves only the roster. */
export const localReaders = new Map();

export function readerFor(pool, base, mime) {
    let reader = pool.get(mime);
    if (!reader) {
        reader = {session: new Session(codecUrl(base, "application/x-mtron", mime)), cache: new Map()};
        pool.set(mime, reader);
    }
    return reader;
}

/* a json answer is structure; anything else (noobj, a fail, a ui rendering) stays text */
export function jsonOrText(text) {
    try {
        return JSON.parse(text);
    } catch (ignored) {
        return text;
    }
}

/* EVERY READ STANDS WHERE THE TAB STANDS. a session keeps the machine its last frame ended in, so a read states the
   tab's place (the console's frame, the root while it has none) rather than trusting where its reader was left */
export function framed(instance, expr) {
    return (instance.console ? instance.console.framePrefix() : "move(" + angleQuoted("::") + ")..") + String(expr);
}

/* the console's framing over the lossless JSON out codec: the session a panel reads machine data from. the answer
   is JSON, parsed by the JS serializer's fromJSON. */
export function evaluateDataOn(instance, expr) {
    if (!instance.dataReader) {
        instance.dataReader = new Session(codecUrl(instance.wsBase, "application/x-mtron", "application/x-mtron+json"));
    }
    return instance.dataReader.request(framed(instance, expr));
}

/* one instance's data, read as a mime and cached per place: a `~` address reads differently at another frame */
export function readAsOn(instance, mime, vid) {
    const reader = readerFor(instance.readers, instance.wsBase, mime);
    const request = framed(instance, deref(vid));
    if (reader.cache.has(request)) return Promise.resolve(reader.cache.get(request));
    return reader.session.request(request).then((text) => {
        const value = jsonOrText(text);
        reader.cache.set(request, value);
        return value;
    });
}

/* the same read, never answered from the cache: for a value that changes (the session's page) */
export function readFreshOn(instance, mime, vid) {
    return readerFor(instance.readers, instance.wsBase, mime).session.request(framed(instance, deref(vid))).then(jsonOrText);
}

/* the page's own machine, which the roster is read from: an absolute read, asked again every time (a cached roster
   never showed a machine that joined after the first read) */
export function localRead(mime, vid) {
    return readerFor(localReaders, localBase, mime).session.request(deref(vid)).then(jsonOrText);
}

export function readJsonOn(instance, vid) {
    return readAsOn(instance, "application/json", vid);
}

export function readPrettyOn(instance, vid) {
    return readAsOn(instance, "application/x-mtron-ui", vid)
        .then((value) => typeof value === "string" ? value : String(value));
}

/* evaluate an arbitrary expression on the JSON socket — a panel that needs a
   projection (a tree, a count) instead of one object's value. */
export function evalJsonOn(instance, expr) {
    return readerFor(instance.readers, instance.wsBase, "application/json").session.request(framed(instance, expr)).then(jsonOrText);
}

/* evaluate one expression on the x-mtron (structural) socket — unit- and
   vid-preserving; the json codec drops tids/vids, so the stats strip and
   the panels that need the raw machine form read through here. a BACKGROUND read
   passes its own pool: its queue is separate, so a panel's probes (several reads deep)
   never hold the page's polls behind them. A CALL THAT RUNS FOR MINUTES ASKS FOR ITS OWN
   WAIT — a chat answers when the model is done, and 0 means no timer at all; every other
   read keeps the 15 s ceiling. a machine that does not answer (a timeout, a dropped
   socket) answers "" at once, so one aborted sys_stat() never stalls the reads queued
   behind it. */
export function evalMtronOn(instance, expr, pool, timeoutMs) {
    const reader = readerFor(pool || instance.readers, instance.wsBase, "application/x-mtron");
    return reader.session.request(framed(instance, expr), timeoutMs).catch(() => "");
}
