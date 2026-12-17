package org.ymxs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.ymxs.YMXS.Multi;

/**
 * Reads and writes YMXS JSON (doc/json.md). {@link Json} converts
 * between records and JSON trees; {@link Layout} sets line breaks;
 * {@link Written.Reader} preserves numeric tokens for error reports.
 *
 * <p>Transformation lookups are optional. A mapping is written as the
 * part of each register a row sets, 0 for the identity, and reads back as
 * the same parts; the sources and the transformations of a tune are
 * written and read in list order.
 *
 * <p>Reading text emitted by this class and writing it again returns
 * identical text.
 */
public final class Text {

    private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(
            new SimpleModule().addDeserializer(JsonNode.class, new Written.Reader()));

    private static final ObjectWriter WRITER = MAPPER.writer(new Layout());

    private Text() {
    }

    /** {@code multi} as JSON text. */
    public static String write(Multi multi) {
        try {
            return WRITER.writeValueAsString(Json.of(multi)) + "\n";
        } catch (JsonProcessingException wrong) {
            throw new IllegalStateException("a multi that will not write", wrong);
        }
    }

    /** {@code text} without the byte order mark, U+FEFF, at its start
     *  (json.md 1.3, csv.md 1.2), which some editors write in a UTF-8
     *  file. */
    static String unmarked(String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    /**
     * Every multi in {@code text}, one after another. JSON puts no
     * count in front of a stream of values, so a reader reads this
     * where several files are handed to it as one.
     *
     * @throws IllegalArgumentException where the text is not JSON, not this
     *     form, or is a structure no player plays
     */
    public static java.util.List<Multi> readAll(String text) {
        java.util.List<Multi> out = new java.util.ArrayList<>();
        try (com.fasterxml.jackson.databind.MappingIterator<com.fasterxml.jackson.databind
                .JsonNode> trees = MAPPER.readerFor(
                        com.fasterxml.jackson.databind.JsonNode.class)
                        .readValues(unmarked(text))) {
            // hasNextValue and nextValue throw a parse error as it is;
            // hasNext and next wrap it in an unchecked exception
            while (trees.hasNextValue()) {
                out.add(Json.multi(trees.nextValue()));
            }
        } catch (java.io.IOException wrong) {
            throw new IllegalArgumentException("this is not JSON: " + wrong.getMessage(),
                    wrong);
        }
        return out;
    }

    /** The multi in {@code text}.
     *
     * @throws IllegalArgumentException where the text is not JSON, not this
     *     form, or is a structure no player plays
     */
    public static Multi read(String text) {
        try {
            com.fasterxml.jackson.databind.JsonNode tree = MAPPER.readTree(unmarked(text));
            // A text with no JSON value in it parses to a missing node rather
            // than a fault, so the reader reports the first condition of
            // json.md 8.1 here rather than the second: an empty text is not
            // JSON, and a reader that read on would report the absent format.
            if (tree == null || tree.isMissingNode()) {
                throw new IllegalArgumentException("this is not JSON: EOF");
            }
            return Json.multi(tree);
        } catch (JsonProcessingException wrong) {
            throw new IllegalArgumentException("this is not JSON: "
                    + wrong.getOriginalMessage(), wrong);
        }
    }
}
