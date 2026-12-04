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

package studio.phaseshift.metatron.furi.form;

import java.util.List;

/*
 * @author Marko A. Rodriguez (http://markorodriguez.com)
 */
public class SAXPXXXfURI extends SXXPXXXfURI {

    protected final String host;
    protected final int port;

    public SAXPXXXfURI(final String scheme, final String host, final int port, final List<String> path) {
        super(scheme, path);
        // an empty host is kept under a scheme: it is the empty authority of file:///a/b/c, which prints its // and
        // names no machine. With no scheme it has no spelling (///a reads as a path), so it is no host
        this.host = null != host && host.isEmpty() && null == scheme ? null : host;
        this.port = null == this.host ? -1 : port;
    }

    @Override
    public String host() {
        return this.host;
    }

    @Override
    public int port() {
        return this.port;
    }
}
