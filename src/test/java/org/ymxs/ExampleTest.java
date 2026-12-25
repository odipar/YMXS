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
 * Compares the example tune with the documents that quote it. json.md 10.1
 * must be equal to {@code doc/tunes/example.json}, and csv.md 8.1 to
 * {@code doc/tunes/example.csv}.
 *
 * <p>{@code RecordTest} does the same for its record, in SPEC.md 7.6.
 */
final class ExampleTest {

    /** The first fenced block of the document, without its fences. */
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

    /** The block after this clause, without its fences. */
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

    /** Compares the table of json.md 10.3 with the tune. Each row is one
     *  operation, or the changes in a range of rows, with its source, target,
     *  parts and transformations. Every operation of the tune must be in the
     *  table. */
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
            assertEquals(operation.startsWith("Change") ? 2 : 1, parts.size(),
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
            } else if (operation.startsWith("Change ")) {
                int number = parts.get(0).get(0).intValue();
                assertEquals(parts.get(1).get(0).intValue() - number, last - first, line);
                for (int row = first; row <= last; row++) {
                    assertEquals(-1, timer.get("source").get(row).intValue(),
                            "a change sets no source");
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

    /** The names of the transformations that {@code parts} select, in order.
     *  Those of 0 and -1 are left out. */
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

    /** Every timer and row with an operation, a claim or a restore, sorted as
     *  text. */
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

    /** The parts that a start of {@code timer} in row {@code at} sets, in the
     *  order of the registers of its target (json.md 6.7). */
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
