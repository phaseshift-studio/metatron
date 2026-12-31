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

package studio.phaseshift.metatron.isa.m.web.space.http;

import org.jsoup.Connection;
import org.jsoup.Jsoup;
import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.furi.q.PartQ;
import studio.phaseshift.metatron.isa.m.mach.type.Network;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.type.Rec;
import studio.phaseshift.metatron.isa.m.type.Str;
import studio.phaseshift.metatron.isa.m.type.Type;
import studio.phaseshift.metatron.isa.m.type.impl.TypeBuilder;
import studio.phaseshift.metatron.isa.m.web.type.MIME;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.TreeMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static studio.phaseshift.metatron.Tokens.HEADER;
import static studio.phaseshift.metatron.Tokens.HOST;
import static studio.phaseshift.metatron.Tokens.INSTSET;
import static studio.phaseshift.metatron.furi.q.QCollection.MIMEQ_PATTERN;
import static studio.phaseshift.metatron.furi.q.QCollection.PARTQ_PATTERN;
import static studio.phaseshift.metatron.isa.m.mInstSet.REC_TYPE;
import static studio.phaseshift.metatron.isa.m.mInstSet.URI_TYPE;
import static studio.phaseshift.metatron.isa.m.type.InstSet.INSTSET_TYPE;
import static studio.phaseshift.metatron.isa.m.type.NoObj.noobj;
import static studio.phaseshift.metatron.isa.m.type.impl.MBytes.bytes;
import static studio.phaseshift.metatron.isa.m.type.impl.MFail.fail;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec;
import static studio.phaseshift.metatron.isa.m.type.impl.MRec.rec0;
import static studio.phaseshift.metatron.isa.m.type.impl.MStr.str;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.HTTP_TID;
import static studio.phaseshift.metatron.isa.m.web.webInstSet.WEB_ISA_TID;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * HTTP_CLIENT — a connectionless reader and writer of the web, and a PEER once constructed: like every client, its
 * constructor indexes it into the network ({@code ~::net/peer/<key>}), and the network reaches it through the
 * instructions it declares — {@code from} as an HTTP GET and {@code to} as an HTTP POST, and NO {@code eval}: a POST
 * stores what it is sent and evaluates nothing, so this client is never a place to ship a program.
 * <pre>
 *   http_client::[host=><http://markorodriguez.com>]   [-- one site --]
 *   http_client::[host=><http://#>]                    [-- the whole web: the gateway --]
 *   http_client::[host=><https://#>]                   [-- the whole web over tls --]
 * </pre>
 * THE GATEWAY IS A CLIENT SOMEONE CONSTRUCTED. A read never connects, so an http(s) address answers only through a client a
 * boot or a program built. A wildcard host covers every authority its pattern matches, and the network prefers an
 * exact authority to it, so a site-specific client wins for its site. A machine that must not reach the web declares
 * neither wildcard.
 * <p>
 * Each override is the native itself with an http body, so a call arrives as it was written — the FULL address (with
 * authority) in arg(0), sent verbatim, its {@code ?mimeq} included: the far side renders it, which is how an mtron
 * server serves a read {@code ?mimeq=application/json}.
 * <p>
 * A CLIENT'S HEADERS GO WITH EVERY REQUEST IT MAKES — its GET, its POST and the HEAD its status asks — and a client is
 * one peer, so the headers a site needs ride on that site's own client:
 * {@code http_client::[host=><https://api.github.com>,header=>['Authorization'=>'Bearer <token>']]}. They are the
 * origin's they were asked of: a redirect that leaves it is followed without them.
 */
public final class httpClient {

    public static final fURI HTTP_CLIENT_TID = WEB_ISA_TID.extend("http").extend("http_client");

    /**
     * how long an http client's status may wait for the server to answer its HEAD — the connect and the response both —
     * before it reads not live
     */
    private static final Duration STATUS_TIMEOUT = Duration.ofSeconds(2);

    public static final Type HTTP_CLIENT_TYPE = TypeBuilder.build()
            .tid(HTTP_TID)
            .vid(HTTP_CLIENT_TID)
            // what a user writes; inst (from/to) and status are the constructor's own, so neither is declared here
            .isaPredicate(rec(
                            uri(HOST), URI_TYPE,
                            uri(INSTSET).maybe().asUri(), INSTSET_TYPE,
                            uri(HEADER).maybe().asUri(), REC_TYPE),
                    mutableMap(
                            uri(HOST), "the authority the client serves, and its claim: the network indexes the client under it and sends every read and write of an address it covers through the client. one site (http://markorodriguez.com) or a wildcard (http://#, https://#: the web gateway), and an exact authority answers before a wildcard",
                            uri(INSTSET).maybe(), "the instruction set of the operations this connection supplies",
                            uri(HEADER).maybe(), "the http headers the client sends with every request it makes (its GET, its POST, the HEAD its status asks), name => value: ['Authorization'=>'Bearer <token>','Accept'=>'application/json']. a redirect that leaves the origin asked is followed without them, a name the http stack sets itself (Host, Content-Length, Connection, Expect, Upgrade) is refused, and they are kept in the client's rec, where every request reads them"))
            .constructor(socket -> {
                final HttpClient client = new HttpClient(socket.asRec().at(uri(HOST)), socket.asRec().at(uri(HEADER)).orElse(rec0()).asRec());
                Network.Helper.index(client);
                return client;
            })
            .desc("""
                    an http client: a peer the network reads through with an http GET (from) and writes through with an http POST (to); it serves no eval.
                    a read never connects: an http(s) address answers only through a client someone constructed, and a wildcard host is the web gateway.
                    a document is reified by its content type (html::T, json::T, ... < str::T), and is a str until it is parsed: .as(rec::T) gives it a structure to traversal.
                    """)
            .example(
                    "http_client::[host=><http://#>]                                                           [-- the whole web, as one peer: the gateway       --]",
                    "http_client::[host=><https://#>]                                                          [-- the whole web over tls                        --]",
                    "http_client::[host=><https://api.github.com>,header=>['Authorization'=>'Bearer <token>']] [-- one site, its every request authorized        --]",
                    "*<http://phaseshift.studio>                                                               [-- a html::T < str::T, read through the gateway  --]",
                    "*<http://phaseshift.studio>.as(rec::T)>>html/head/title                                   [-- parse the document, then traversal it to the title --]")
            .create();

    private httpClient() {
        // static only
    }

    /**
     * the header names the JDK's http client sets itself and refuses from a caller: a client declaring one could send
     * neither its POST nor the HEAD its status asks, so its construction refuses the name
     */
    static final Set<String> RESTRICTED = Set.of("connection", "content-length", "expect", "host", "upgrade");

    /**
     * the most redirects one read follows, as many as jsoup's own following takes
     */
    private static final int MAX_REDIRECTS = 20;
    private static final int MAX_TEXT_BYTES = 64 * 1024 * 1024;

    /**
     * GET — the web gateway's read, with the client's headers. The document is reified by its content type
     * ({@code html::"..."}, {@code json::...}; a text/plain body takes its file extension's type when it has one). A 404
     * traversals up the path to a containing document and answers the part of it the rest of the path names, when the
     * document is a structure.
     */
    static Obj get(final fURI address, final Rec header) {
        // a bare host reads its root: http://host is http://host/
        final fURI target = 0 == address.segmentLength() && address.hasHost() ? address.asBranch() : address;
        try {
            final Map<String, String> sent = Str.Helper.cleanStrings(header.jvm());
            if (target.hasQ(PARTQ_PATTERN))
                return PartQ.read(target, (key, from, to) -> readBytes(key, sent, from, to), noobj());
            fURI running = target;
            int steps = 0;
            while (true) {
                final boolean plain = MIME.MIMEType.TEXT_PLAIN.value.equals(running.q(MIMEQ_PATTERN));
                final Connection.Response response = fetch(running.toString(), sent, plain);
                if (404 == response.statusCode()) {
                    if (0 == running.segmentLength())
                        return noobj();
                    steps++;
                    running = running.asRelativeNode().retract(1).asAbsolute();
                    continue;
                }
                // An explicit text read may hold a sequence of documents even when the file ends in .json.
                // Read one byte past the limit so a truncated file is never returned as a successful download.
                if (plain && 0 == steps) {
                    if (200 != response.statusCode()) return noobj();
                    final int length = response.bodyAsBytes().length;
                    if (length > MAX_TEXT_BYTES)
                        throw new IOException("text response exceeds " + MAX_TEXT_BYTES + " bytes");
                    final String advertised = response.header("Content-Length");
                    if (null != advertised && !response.hasHeader("Content-Encoding") && length != Long.parseLong(advertised))
                        throw new IOException("incomplete text response");
                    return str(response.body());
                }
                // a text/plain body takes its file extension's type: a .json file served without its content type
                MIME.MIMEType contentType = MIME.MIMEType.of(response.contentType());
                if (MIME.MIMEType.APPLICATION_OCTET_STREAM == contentType)
                    return steps == 0 ? bytes(response.bodyAsBytes()) : noobj();
                if (null == contentType || MIME.MIMEType.TEXT_PLAIN == contentType)
                    contentType = MIME.MIMEType.fromExtension(running.name(), contentType);
                final fURI contentTid = null == contentType ? null : contentType.toTid();
                final Obj document = null != contentTid ? str(response.body(), contentTid, null) : str(response.body());
                final fURI rest = target.scheme(null).host(null).tail(steps).asRelative();
                if (rest.toString().trim().isEmpty())
                    return document;
                if (document.isRec())
                    return document.asRec().at(uri(rest));
                // a document that is text has no part to answer for the rest of the path
                return document.isStr() && 0 == steps ? document : noobj();
            }
        } catch (final Exception e) {
            if (null != e.getMessage() && e.getMessage().contains("no bytes"))
                return noobj();
            return fail(e);
        }
    }

    /** HTTP ranges include their last byte. A server may ignore Range and send the whole representation. */
    private static PartQ.Content readBytes(final fURI key, final Map<String, String> header, final long from, final long to) {
        if (from >= to) return new PartQ.Content(ByteBuffer.allocate(0), null);
        final Map<String, String> sent = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        sent.putAll(header);
        sent.put("Accept-Encoding", "identity");
        sent.remove("Range");
        final boolean range = to != Long.MAX_VALUE;
        if (range) sent.put("Range", "bytes=" + from + "-" + (to - 1));
        try {
            final Connection.Response response = fetch(key.toString(), sent, true);
            if (response.statusCode() == 404) return null;
            final byte[] body = response.bodyAsBytes();
            if (body.length > MAX_TEXT_BYTES)
                throw new IOException("response exceeds " + MAX_TEXT_BYTES + " bytes");
            final ByteBuffer bytes = ByteBuffer.wrap(body);
            if (response.statusCode() == 206) {
                final String bounds = "bytes " + from + "-" + (to - 1) + "/";
                final String received = response.header("Content-Range");
                if (!range || null == received || !received.startsWith(bounds) || body.length != to - from)
                    throw new IOException("unexpected Content-Range " + received);
                final String total = received.substring(bounds.length());
                if (!"*".equals(total) && (!total.matches("[0-9]+") || Long.parseLong(total) < to))
                    throw new IOException("invalid Content-Range " + received);
            } else if (response.statusCode() == 200) {
                final String length = response.header("Content-Length");
                if (null != length && !response.hasHeader("Content-Encoding") && body.length != Long.parseLong(length))
                    throw new IOException("incomplete response");
                bytes.limit((int) Math.min(to, body.length));
                bytes.position((int) Math.min(from, bytes.limit()));
            } else throw new IOException("GET " + key + " answered " + response.statusCode());
            final MIME.MIMEType mime = MIME.MIMEType.of(response.contentType());
            return new PartQ.Content(bytes, null != mime && (mime.isJson() || mime.isMtron()) ? mime : null);
        } catch (final IOException e) {
            throw studio.phaseshift.metatron.util.MTronException.of(e);
        }
    }

    private static Connection request(final String address, final boolean plain) {
        final Connection request = Jsoup.connect(address).ignoreContentType(true).ignoreHttpErrors(true);
        return plain ? request.maxBodySize(MAX_TEXT_BYTES + 1) : request;
    }

    /**
     * ONE GET, ITS REDIRECTS FOLLOWED. A client's headers are declared for the origin it asks: a redirect within that
     * origin keeps them, and one that leaves it is followed without them, as is every hop after it (jsoup's own
     * following carries them to any host, stripping only Authorization and the cookies). A read with no headers is
     * jsoup's own.
     */
    private static Connection.Response fetch(final String address, final Map<String, String> header, final boolean plain) throws IOException {
        if (header.isEmpty())
            return request(address, plain).execute();
        String at = address;
        for (int hop = 0; hop < MAX_REDIRECTS; hop++) {
            final Connection.Response response = request(at, plain).headers(header).followRedirects(false).execute();
            final String location = response.header("Location");
            if (3 != response.statusCode() / 100 || null == location)
                return response;
            final URI here = URI.create(response.url().toExternalForm());
            final URI next = here.resolve(location);
            if (!origin(here).equals(origin(next)))
                return fetch(next.toString(), Map.of(), plain);
            at = next.toString();
        }
        throw new IOException("GET " + address + " redirected more than " + MAX_REDIRECTS + " times");
    }

    /**
     * an address's origin: its scheme, its host and its effective port
     */
    private static String origin(final URI address) {
        final int port = -1 != address.getPort() ? address.getPort() : "https".equalsIgnoreCase(address.getScheme()) ? 443 : 80;
        return address.getScheme().toLowerCase() + "://" + address.getHost().toLowerCase() + ":" + port;
    }

    /**
     * ONE-OFF GET — fetch a document's raw text with no MIME reification and no 404 path-traversal.  BootLoader uses this
     * to load a boot profile from a URL ({@code boot=><http://…/x.mtron>}); the body is returned verbatim.  Throws on
     * a non-2xx answer or a transport error.
     */
    public static String fetchText(final fURI address) throws IOException {
        final Connection.Response response = Jsoup.connect(address.toString())
                .ignoreContentType(true)
                .ignoreHttpErrors(true)
                .execute();
        if (response.statusCode() / 100 != 2)
            throw new IOException("GET " + address + " answered " + response.statusCode());
        return response.body();
    }

    /**
     * POST — {@code obj.to(<uri>)} writes the obj, the lhs, as the native's: the mime is the address's {@code ?mimeq} or
     * json, the body that mime's bytes, sent with the client's headers (the body's mime names its content type over
     * theirs). The answer is the native {@code to}'s, the obj written (its range is the lhs's — the type system checks
     * it), so a reply the far side sends back is not the write's answer; a refusal (no 2xx) is a fail.
     */
    static Obj post(final Obj obj, final fURI address, final Rec header) {
        try {
            final MIME.MIMEType mime = Optional.ofNullable(MIME.MIMEType.of(address.q(MIMEQ_PATTERN))).orElse(MIME.MIMEType.APPLICATION_JSON);
            final HttpRequest.Builder request = HttpRequest.newBuilder()
                    .uri(java.net.URI.create(address.removeQ(MIMEQ_PATTERN).toString()))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(
                            mime.toBytes(Network.Helper.networkNormalize(obj, address))));
            Str.Helper.cleanStrings(header.jvm()).forEach(request::header);
            request.setHeader(MIME.MIMEType.VALUE, mime.value);
            final HttpResponse<byte[]> response;
            try (final java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient()) {
                response = client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            }
            return 2 == response.statusCode() / 100
                    ? obj
                    : fail("POST %s answered %s", address, response.statusCode());
        } catch (final Exception e) {
            return fail(e);
        }
    }

    /**
     * Is a server answering at {@code host}, asked with the client's headers? ANY response is a live server (a 404 still
     * answers); a refused or timed-out connection is not.
     */
    static boolean head(final fURI host, final Rec header) {
        try (final java.net.http.HttpClient client = java.net.http.HttpClient.newBuilder().connectTimeout(STATUS_TIMEOUT).build()) {
            final HttpRequest.Builder request = HttpRequest.newBuilder()
                    .uri(java.net.URI.create(host.toString()))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .timeout(STATUS_TIMEOUT);
            Str.Helper.cleanStrings(header.jvm()).forEach(request::header);
            client.send(request.build(), HttpResponse.BodyHandlers.discarding());
            return true;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (final Exception e) {
            return false;
        }
    }
}
