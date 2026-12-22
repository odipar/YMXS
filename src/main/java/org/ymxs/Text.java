package org.ymxs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import org.ymxs.YMXS.Multi;

/**
 * Reads and writes tunes as JSON text (doc/json.md). {@link Json} converts a
 * tune to a JSON tree and back, {@link Layout} decides where a line ends, and
 * {@link Written} keeps a number as it is in the file, for messages.
 *
 * <p>A file that this class wrote is the same, byte for byte, after it is
 * read and written again.
 */
public final class Text {

    private static final ObjectMapper MAPPER = new ObjectMapper().registerModule(
            new SimpleModule().addDeserializer(JsonNode.class, new Written.Reader()));

    private static final ObjectWriter WRITER = MAPPER.writer(new Layout());

    private Text() {
    }

    /** The JSON text of {@code multi}. */
    public static String write(Multi multi) {
        try {
            return WRITER.writeValueAsString(Json.of(multi)) + "\n";
        } catch (JsonProcessingException wrong) {
            throw new IllegalStateException("a multi that will not write", wrong);
        }
    }

    /** The text without the byte order mark, U+FEFF, that some editors write
     *  at the start of a UTF-8 file (json.md 1.3, csv.md 1.2). */
    static String unmarked(String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    /**
     * The text of a file in UTF-8.
     *
     * @throws IllegalArgumentException where the file is not UTF-8, with the
     *     line, from 1, and the first wrong byte (json.md 1.3, csv.md 1.2)
     */
    public static String decoded(byte[] file) {
        ByteBuffer in = ByteBuffer.wrap(file);
        CharBuffer out = CharBuffer.allocate(file.length);
        // after an error the position of the input is at the first wrong byte
        if (!StandardCharsets.UTF_8.newDecoder().decode(in, out, true).isError()) {
            return out.flip().toString();
        }
        int line = 1;
        for (int at = 0; at < in.position(); at++) {
            if (file[at] == '\n') {
                line++;
            }
        }
        throw new IllegalArgumentException("this is not UTF-8: line " + line + " has the byte "
                + HexFormat.of().withUpperCase().toHexDigits(file[in.position()]));
    }

    /**
     * Every multi in the text. Several files can come one after another in
     * one stream.
     *
     * @throws IllegalArgumentException where the text is not JSON, does not
     *     follow json.md, or a tune in it has an error
     */
    public static java.util.List<Multi> readAll(String text) {
        java.util.List<Multi> out = new java.util.ArrayList<>();
        try (com.fasterxml.jackson.databind.MappingIterator<com.fasterxml.jackson.databind
                .JsonNode> trees = MAPPER.readerFor(
                        com.fasterxml.jackson.databind.JsonNode.class)
                        .readValues(unmarked(text))) {
            // hasNextValue and nextValue throw the error of the parser
            // itself, and hasNext and next wrap it in another
            while (trees.hasNextValue()) {
                out.add(Json.multi(trees.nextValue()));
            }
        } catch (java.io.IOException wrong) {
            throw new IllegalArgumentException("this is not JSON: " + wrong.getMessage(),
                    wrong);
        }
        return out;
    }

    /** The first multi in the text.
     *
     *  @throws IllegalArgumentException where the text is not JSON, does not
     *      follow json.md, or a tune in it has an error */
    public static Multi read(String text) {
        try {
            com.fasterxml.jackson.databind.JsonNode tree = MAPPER.readTree(unmarked(text));
            // For an empty text the parser returns a missing node without an
            // error. It is reported here as text that is not JSON, the first
            // error of json.md 8.1. Otherwise the message would be about a
            // missing format key.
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
