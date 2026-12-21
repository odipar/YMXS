package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The example tune against the documents that quote it.
 *
 * <p>json.md 10.1 quotes {@code doc/tunes/example.json} whole and csv.md
 * 8.1 quotes {@code doc/tunes/example.csv} whole. A quoted file is a
 * second copy of it, and a reader of the form reads that copy, so
 * this requires each block equal to the file it quotes: a tune written
 * again moves both.
 *
 * <p>{@code RecordTest} reads the record of that tune out of SPEC.md 7.6
 * the same way, and {@code ParityTest} crosses every tune of
 * {@code doc/tunes} both ways.
 */
final class ExampleTest {

    /** The first fenced block of the document, its fences off. */
    private static String fenced(Path at) throws IOException {
        List<String> lines = Files.readAllLines(at);
        int from = -1;
        for (int line = 0; line < lines.size() && from < 0; line++) {
            if (lines.get(line).startsWith("```") && lines.get(line).length() > 3) {
                from = line;
            }
        }
        assertTrue(from >= 0, at + " has no fenced block with a language on it");
        StringBuilder said = new StringBuilder();
        for (int line = from + 1; line < lines.size(); line++) {
            if (lines.get(line).startsWith("```")) {
                return said.toString().strip();
            }
            said.append(lines.get(line)).append('\n');
        }
        throw new AssertionError(at + " has a fenced block that does not end");
    }

    /** The block after the clause named, its fences off. */
    private static String quoted(Path at, String clause) throws IOException {
        List<String> lines = Files.readAllLines(at);
        int from = -1;
        for (int line = 0; line < lines.size(); line++) {
            if (lines.get(line).startsWith(clause)) {
                from = line;
            }
        }
        assertTrue(from >= 0, at + " has no clause " + clause);
        StringBuilder said = new StringBuilder();
        boolean inside = false;
        for (int line = from; line < lines.size(); line++) {
            if (lines.get(line).startsWith("```")) {
                if (inside) {
                    return said.toString().strip();
                }
                inside = true;
                continue;
            }
            if (inside) {
                said.append(lines.get(line)).append('\n');
            }
        }
        throw new AssertionError(at + " lacks a quote under " + clause);
    }

    @Test
    void theJsonTheDocumentQuotesIsTheFile() throws IOException {
        assertEquals(Files.readString(Path.of("doc/tunes/example.json")).strip(),
                fenced(Path.of("doc/json.md")),
                "json.md 10.1 quotes another tune than doc/tunes/example.json");
    }

    @Test
    void theCsvTheDocumentQuotesIsTheFile() throws IOException {
        assertEquals(Files.readString(Path.of("doc/tunes/example.csv")).strip(),
                quoted(Path.of("doc/csv.md"), "**8.1**"),
                "csv.md 8.1 quotes another tune than doc/tunes/example.csv");
    }

    /** The table of json.md 10.3 against the tune file, its runs read
     *  (json.md 1.9): a row of the table is an operation of the file, or a
     *  remap a row from its first row to its last, with the source, the
     *  target, the parts and the transformations it lists, and every
     *  operation of the file is in a row of the table. */
    @Test
    void theFadeTableMatchesTheTuneFile() throws IOException {
        String document = Files.readString(Path.of("doc/json.md"));
        String section = document.substring(document.indexOf("**10.3"));
        JsonNode tune = new ObjectMapper().readTree(TextTest.expanded(
                Files.readString(Path.of("doc/tunes/fade.json"))))
                .get("tunes").get(0);
        Matcher rows = Pattern.compile("^\\| (\\d+)(?: to (\\d+))? \\| ([^|]+) \\| ([^|]+)"
                + " \\| ([^|]+) \\|$", Pattern.MULTILINE).matcher(section);
        List<String> listed = new ArrayList<>();
        while (rows.find()) {
            String line = rows.group();
            int first = Integer.parseInt(rows.group(1));
            int last = rows.group(2) == null ? first : Integer.parseInt(rows.group(2));
            String operation = rows.group(3);
            Matcher named = Pattern.compile("Timer [A-D]").matcher(operation);
            assertTrue(named.find(), "a timer in " + line);
            for (int row = first; row <= last; row++) {
                listed.add(named.group() + " at row " + row);
            }
            JsonNode timer = tune.get(named.group().replace("Timer ", "timer"));
            List<JsonNode> parts = new ArrayList<>();
            for (String part : all("`(\\[[0-9,]+\\]|-1)`", rows.group(5))) {
                parts.add(new ObjectMapper().readTree(part));
            }
            assertEquals(operation.startsWith("Remap") ? 2 : 1, parts.size(),
                    "the parts of " + line);
            assertEquals(selected(tune, parts), all("`(V\\d+)`", rows.group(4)),
                    "the transformations of " + line);
            if (operation.contains(" starts ")) {
                int source = timer.get("source").get(first).intValue();
                assertTrue(source > 0, "a start sets a source: " + line);
                assertEquals(List.of(tune.get("sources").get(source - 1).get("name").asText(),
                        Tunes.name(Tunes.target(timer.get("target").get(first).intValue()))),
                        all("`([^`]+)`", operation), "the source and the target of " + line);
                assertEquals(parts.get(0), parts(timer, first), line);
            } else if (operation.startsWith("Remap ")) {
                int number = parts.get(0).get(0).intValue();
                assertEquals(parts.get(1).get(0).intValue() - number, last - first, line);
                for (int row = first; row <= last; row++) {
                    assertEquals(-1, timer.get("source").get(row).intValue(),
                            "a remap sets no source");
                    assertEquals(-1, timer.get("stop").get(row).intValue(), "and no stop");
                    assertEquals(number + row - first,
                            timer.get("mapping").get("r8").get(row).intValue(), line);
                }
            } else {
                assertTrue(operation.startsWith("Stop "), line);
                assertEquals(1, timer.get("stop").get(first).intValue(), line);
                for (JsonNode column : timer.get("mapping")) {
                    assertEquals(parts.get(0), column.get(first), line);
                }
            }
        }
        assertEquals(operations(tune), listed.stream().sorted().toList(),
                "json.md 10.3 lists each operation of doc/tunes/fade.json");
    }

    /** The first group of each match of {@code pattern} in {@code cell}. */
    private static List<String> all(String pattern, String cell) {
        return Pattern.compile(pattern).matcher(cell).results()
                .map(match -> match.group(1)).toList();
    }

    /** The names of the transformations {@code parts} select, in order: a
     *  part of 0 is the identity, and -1 is no list of parts. */
    private static List<String> selected(JsonNode tune, List<JsonNode> parts) {
        List<String> out = new ArrayList<>();
        for (JsonNode list : parts) {
            for (JsonNode part : list) {
                if (part.intValue() > 0) {
                    out.add(tune.get("transformations").get(part.intValue() - 1).get("name")
                            .asText());
                }
            }
        }
        return out;
    }

    /** Each timer and row at which some column of a timer object of {@code
     *  tune} is other than -1, in the order of their text. */
    private static List<String> operations(JsonNode tune) {
        List<String> out = new ArrayList<>();
        for (YMXS.Timer timer : YMXS.Timer.values()) {
            JsonNode columns = tune.path("timer" + timer.name());
            for (int row = 0; row < tune.get("rows").intValue(); row++) {
                boolean acts = false;
                for (JsonNode column : columns) {
                    for (JsonNode one : column.isObject() ? column : List.of(column)) {
                        acts = acts || one.get(row).intValue() != -1;
                    }
                }
                if (acts) {
                    out.add("Timer " + timer.name() + " at row " + row);
                }
            }
        }
        return out.stream().sorted().toList();
    }

    /** The parts a start of {@code timer} sets at row {@code at}, in the
     *  order of the registers of its target, out of the column of each
     *  register of the mapping object (json.md 6.7). */
    private static JsonNode parts(JsonNode timer, int at) {
        com.fasterxml.jackson.databind.node.ArrayNode out =
                new ObjectMapper().createArrayNode();
        for (YMXS.Register register : Tunes.registers(Tunes.target(
                timer.get("target").get(at).intValue()))) {
            out.add(timer.get("mapping").get(Json.name(register)).get(at));
        }
        return out;
    }
}
