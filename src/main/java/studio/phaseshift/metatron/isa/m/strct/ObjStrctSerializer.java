/*
 * metatron: a ring-oriented distributed virtual machine and language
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

package studio.phaseshift.metatron.isa.m.strct;

import studio.phaseshift.metatron.furi.fURI;
import studio.phaseshift.metatron.isa.m.type.Obj;
import studio.phaseshift.metatron.isa.m.web.type.AbstractObjSerializer;
import studio.phaseshift.metatron.isa.m.web.type.ObjmtronSerializer;
import studio.phaseshift.metatron.util.IteratorUtil;
import studio.phaseshift.metatron.util.MTronException;
import studio.phaseshift.metatron.util.PipeDrawingUtility;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static studio.phaseshift.metatron.Tokens.TYPE;
import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.HISTO_STR_TID;
import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.MTRX_STR_TID;
import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.PIPE_STR_TID;
import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.PNT_STR_TID;
import static studio.phaseshift.metatron.isa.m.strct.strctInstSet.STRCT_ISA_TID;
import static studio.phaseshift.metatron.isa.m.sys.ui.graphitty.Graphitty.viewLength;
import static studio.phaseshift.metatron.isa.m.type.impl.MUri.uri;
import static studio.phaseshift.metatron.util.CommonUtil.mutableMap;

/**
 * The serializer of the strct str types, one configuration per type ({@link #of}). An {@code adj_rec} is written as
 * the {@code mtrx_str} or the {@code pipe_str} asked for, and an adjacency matrix reads back into an {@code adj_rec}.
 * A uri keeps its branches in {@code pipe_str}. Point plots, list matrices, pipe drawings and histograms are display only.
 */
public class ObjStrctSerializer extends AbstractObjSerializer<String> {

    public static final fURI OBJ_STRCT_SERIALIZER_TID = STRCT_ISA_TID.extend("serializer/obj_strct");

    private static final ObjStrctSerializer HISTOGRAM = new ObjStrctSerializer(HISTO_STR_TID);
    private static final ObjStrctSerializer MATRIX = new ObjStrctSerializer(MTRX_STR_TID);
    private static final ObjStrctSerializer POINTS = new ObjStrctSerializer(PNT_STR_TID);
    private static final ObjStrctSerializer PIPES = new ObjStrctSerializer(PIPE_STR_TID);

    /**
     * The configuration that writes the requested str type.
     */
    public static ObjStrctSerializer of(final fURI type) {
        if (HISTO_STR_TID.equals(type))
            return HISTOGRAM;
        if (MTRX_STR_TID.equals(type))
            return MATRIX;
        if (PNT_STR_TID.equals(type))
            return POINTS;
        if (PIPE_STR_TID.equals(type))
            return PIPES;
        throw MTronException.of("no strct serializer writes %s", type);
    }

    /**
     * The configuration is the rec the serializer is built with, so building one writes nothing: an edit of a rec at a
     * vid is a space write, and the configurations share their vid.
     */
    private ObjStrctSerializer(final fURI type) {
        super(mutableMap(Map.of(uri(TYPE), uri(type))), OBJ_STRCT_SERIALIZER_TID, OBJ_STRCT_SERIALIZER_TID);
    }

    private fURI strType() {
        return this.at(uri(TYPE)).uriValue();
    }

    @Override
    public String write(final Obj value) {
        if (MTRX_STR_TID.equals(this.strType()))
            return value.isLst() ? drawRows(value.lstValue()) : AdjacencyMatrix.draw(value.asRec());
        if (value.isNoObj()) return "";
        if (HISTO_STR_TID.equals(this.strType())) return Histogram.draw(value);
        if (PNT_STR_TID.equals(this.strType())) return PointPlot.draw(value);
        if (value.isType() || value.isInstSet()) return SchemaDrawing.draw(value);
        if (value.isObjs()) {
            try (final var stream = value.stream()) {
                final var iterator = stream.iterator();
                if (!iterator.hasNext()) return "";
                final Obj first = iterator.next();
                final Stream<Obj> all = Stream.concat(Stream.of(first), IteratorUtil.stream(iterator));
                return first.isType() ? SchemaDrawing.draw(all) : PipeDrawingUtility.drawBoxes(all);
            }
        }
        if (value.isLst()) return PipeDrawingUtility.drawBoxes(value.stream());
        return value.isUri() ? PipeDrawingUtility.draw(value.uriValue()) : PipeDrawingUtility.draw(value.asRec());
    }

    /** Keep row and column order, including repeated cells. Only the outer two lists supply axes. */
    private static String drawRows(final List<Obj> rows) {
        if (rows.isEmpty()) return "";
        final int columns = rows.getFirst().lstValue().size();
        final int[] widths = new int[columns];
        final String[][] cells = new String[rows.size()][];
        int index = 0;
        for (final Obj row : rows) {
            final List<Obj> values = row.lstValue();
            if (values.size() != columns)
                throw MTronException.of("matrix row %d has %d columns, expected %d", index + 1, values.size(), columns);
            final String[] line = new String[columns];
            int column = 0;
            for (final Obj value : values) {
                final String text = ObjmtronSerializer.single().write(value).replace("\r", "\\r").replace("\n", "\\n");
                line[column] = text;
                widths[column] = Math.max(widths[column], viewLength(text));
                column++;
            }
            cells[index++] = line;
        }
        final StringBuilder matrix = new StringBuilder("\n");
        for (final String[] line : cells) {
            matrix.append("│");
            for (int column = 0; column < columns; column++)
                matrix.append(" ".repeat(1 + widths[column] - viewLength(line[column]))).append(line[column]);
            matrix.append(" │\n");
        }
        return matrix.toString();
    }

    @Override
    public Obj read(final String matrix) {
        if (!MTRX_STR_TID.equals(this.strType()))
            throw MTronException.of("a %s does not read back, only a %s does", this.strType(), MTRX_STR_TID);
        return AdjacencyMatrix.read(matrix);
    }

    @Override
    public Obj inputBytes(final ByteBuffer bytes) {
        return this.read(StandardCharsets.UTF_8.decode(bytes).toString());
    }
}
