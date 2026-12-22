package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads a row of a table in a document, by the first cell of its header and
 *  that of the row. */
final class Figures {
    private Figures() {}

    private static final String SEPARATOR = "\\|(?:\\s*:?-+:?\\s*\\|)+";

    private static String[] cells(String line) {
        return line.substring(1, line.length() - 1).split("(?<!\\\\)\\|", -1);
    }

    /** Checks the tables of a document, apart from those in fenced blocks. */
    static void checkTables(String text, String file) {
        String[] lines = text.split("\\R");
        boolean fenced = false;
        int width = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.startsWith("```")) {
                fenced = !fenced;
            }
            if (fenced || line.length() < 2 || !line.startsWith("|") || !line.endsWith("|")) {
                width = 0;
                continue;
            }
            if (width == 0) {
                assertTrue(i + 1 < lines.length && lines[i + 1].strip().matches(SEPARATOR),
                        file + " has a table without a separator at line " + (i + 1));
                width = cells(line).length;
            }
            assertEquals(width, cells(line).length, file + " line " + (i + 1));
        }
    }

    static List<String> row(String text, String header, String label) {
        var cells = rows(text, header, label).get(label);
        assertNotNull(cells, "Missing row " + header + " / " + label);
        return cells;
    }

    static Map<String, List<String>> rows(String text, String header) {
        return rows(text, header, "");
    }

    private static Map<String, List<String>> rows(String text, String header, String selected) {
        Map<String, List<String>> found = new LinkedHashMap<>();
        int width = 0;
        String[] lines = text.split("\\R");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.length() < 2 || !line.startsWith("|") || !line.endsWith("|")) {
                width = 0;
                continue;
            }
            String[] cells = cells(line);
            if (width == 0) {
                if (cells[0].strip().equals(header) && i + 1 < lines.length
                        && lines[i + 1].strip().matches(SEPARATOR)) {
                    width = cells.length;
                    assertEquals(width, cells(lines[i + 1].strip()).length, line);
                    i++;
                }
            } else {
                assertEquals(width, cells.length, line);
                String label = cells[0].strip();
                if (!selected.isEmpty() && !selected.equals(label)) {
                    continue;
                }
                var values = Arrays.stream(cells).skip(1).map(String::strip).toList();
                assertNull(found.put(label, values), "Duplicate row " + header + " / " + label);
            }
        }
        return found;
    }

    static long value(String text, String header, String label, int column) {
        return Long.parseLong(row(text, header, label).get(column).replace(",", ""));
    }
}
