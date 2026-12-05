/*
 * metatron JS SDK — the single import for future JS/metatron projects.
 *
 *   import { furi, mtronObj, serializer, envelope, session, objPanels }
 *     from './index.js';
 *
 *   furi.f('/a/b').segmentLength()           // addresses (fURI)
 *   serializer.parse('nat::29@/usr/marko/age') // mtron values, both directions
 *   envelope.parse(text).tid                 // an answer's type + vid
 *   new session.Session(url).request(expr)  // one expression, one answer
 *
 * Layered one-way — sdk/ (pure, no DOM) → ui/ (browser) → app/ (page entry
 * points). The sdk/ namespaces run anywhere (node, workers, tests); dom and
 * objPanels are browser-only.
 */
export * as furi from './sdk/furi.js';
export * as mtronObj from './sdk/mtron-obj.js';
export * as serializer from './sdk/obj_mtron_serializer.js';
export * as envelope from './sdk/mtron-envelope.js';
export * as session from './sdk/mtron-session.js';
export * as objPanels from './ui/mtron-obj-panels.js';
export * as dom from './ui/mtron-dom.js';
