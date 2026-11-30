package org.ymxs;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.PrettyPrinter;
import com.fasterxml.jackson.core.util.Instantiatable;
import java.io.IOException;

/**
 * Where the JSON form breaks a line. The library writes the JSON; this
 * class fixes the whitespace alone.
 *
 * <p>Its purpose is reading. A tune's fixed figures are at the top of
 * the tune, and each column is on one line, so a register's values are
 * read across a line and the columns are compared down the file. A long
 * column wraps at {@link #WRAP} values, within the width of a screen.
 *
 * <p>The rule is depth. The outer structures break their lines: the file,
 * a tune, its `rows`, its timers. What is inside those is one item a
 * line: a column, a source. An object a member of a timer, its mapping,
 * is a column a register, and breaks its lines as a timer does.
 */
final class Layout implements PrettyPrinter, Instantiatable<Layout> {

    /** Arrays this deep and shallower put each value on a separate line:
     *  the tunes, the sources. */
    private static final int ARRAYS = 4;

    /** Objects this deep and shallower put each field on a separate
     *  line: the file, a tune, and a tune's columns. */
    private static final int OBJECTS = 4;

    /** Values on one line of a column before it wraps. */
    private static final int WRAP = 20;

    private static final String INDENT = "  ";

    private int depth;
    private final int[] written = new int[128];
    // whether the value open at each depth is an object, and whether that
    // object breaks its lines
    private final boolean[] object = new boolean[128];
    private final boolean[] breaks = new boolean[128];

    @Override
    public Layout createInstance() {
        return new Layout();
    }

    @Override
    public void writeRootValueSeparator(JsonGenerator out) throws IOException {
        out.writeRaw('\n');
    }

    @Override
    public void writeStartObject(JsonGenerator out) throws IOException {
        out.writeRaw('{');
        depth++;
        object[depth] = true;
        breaks[depth] = depth <= OBJECTS || depth == OBJECTS + 1 && object[depth - 1];
    }

    @Override
    public void beforeObjectEntries(JsonGenerator out) throws IOException {
        if (breaks[depth]) {
            newline(out, depth);
        }
    }

    @Override
    public void writeObjectFieldValueSeparator(JsonGenerator out) throws IOException {
        out.writeRaw(": ");
    }

    @Override
    public void writeObjectEntrySeparator(JsonGenerator out) throws IOException {
        out.writeRaw(',');
        if (breaks[depth]) {
            newline(out, depth);
        } else {
            out.writeRaw(' ');
        }
    }

    @Override
    public void writeEndObject(JsonGenerator out, int entries) throws IOException {
        boolean broke = breaks[depth] && entries > 0;
        depth--;
        if (broke) {
            newline(out, depth);
        }
        out.writeRaw('}');
    }

    @Override
    public void writeStartArray(JsonGenerator out) throws IOException {
        out.writeRaw('[');
        depth++;
        written[depth] = 0;
        object[depth] = false;
    }

    @Override
    public void beforeArrayValues(JsonGenerator out) throws IOException {
        if (depth <= ARRAYS) {
            newline(out, depth);
        }
    }

    @Override
    public void writeArrayValueSeparator(JsonGenerator out) throws IOException {
        out.writeRaw(',');
        written[depth]++;
        if (depth <= ARRAYS) {
            newline(out, depth);
        } else if (written[depth] % WRAP == 0) {
            newline(out, depth);
        }
    }

    @Override
    public void writeEndArray(JsonGenerator out, int values) throws IOException {
        boolean broke = depth <= ARRAYS && values > 0;
        depth--;
        if (broke) {
            newline(out, depth);
        }
        out.writeRaw(']');
    }

    private static void newline(JsonGenerator out, int at) throws IOException {
        out.writeRaw('\n');
        for (int i = 0; i < at; i++) {
            out.writeRaw(INDENT);
        }
    }
}
