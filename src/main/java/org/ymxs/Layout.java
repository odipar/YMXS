package org.ymxs;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.PrettyPrinter;
import com.fasterxml.jackson.core.util.Instantiatable;
import java.io.IOException;

/**
 * Decides where a line of the JSON file ends (json.md 9). The library writes
 * the rest.
 *
 * <p>The aim is a file that is easy to read. The file, a tune, its
 * {@code registers}, {@code syncs} and {@code syncSteps}, and its timers have
 * each field on a separate line. A column is on one line, or on several of
 * {@link #WRAP} values, so that the values of a register are next to each
 * other and the columns are below each other. The mapping of a timer has a
 * line for each column too.
 */
final class Layout implements PrettyPrinter, Instantiatable<Layout> {

    /** The arrays up to this depth have each value on a separate line: the
     *  tunes, the sources and the transformations. */
    private static final int ARRAYS = 4;

    /** The objects up to this depth have each field on a separate line: the
     *  file, a tune, and the columns of a tune. */
    private static final int OBJECTS = 4;

    /** The number of values on a line of a column. */
    private static final int WRAP = 20;

    private static final String INDENT = "  ";

    private int depth;
    private final int[] written = new int[128];
    // for each depth, whether the open value is an object, and whether that
    // object has each field on a separate line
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
