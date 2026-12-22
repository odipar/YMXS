package org.ymxs.tool;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.ymxs.Json;

/**
 * The two trees against each other, byte for byte.
 *
 * <p>One input has one output. Java and Go read the same dumps, write the
 * same JSON, cross to CSV and back the same way and report the same
 * faults, so a caller reading either has the same bytes at every step.
 *
 * <p>The tools are run as a caller runs them: the input on standard input,
 * the output on standard output. What is compared is standard output and
 * the exit; a report is prose and is compared where the two write one.
 *
 * <p>Skipped where Go is not installed, or where the Java tools have not
 * been built.
 */
final class ParityTest {

    /** The five tools, by the name each is called by. */
    private static final List<String> TOOLS = List.of("ym-to-ymxs", "ymxs-check",
            "ymxs-csv-to-json", "ymxs-json-to-csv", "ymxs-merge");

    /** The tools whose input is the JSON form (json.md), which alone report
     *  the conditions of json.md 8.1. */
    private static final List<String> READ_JSON =
            List.of("ymxs-check", "ymxs-json-to-csv", "ymxs-merge");

    /** The line of tools.md 7.4 between the tool's name and the text, read
     *  out of the document; the CSV emitter writes the text as a name in a
     *  reported line (csv.md 5.4). */
    private static final String UNWRITABLE = unwritable();

    /** The indented line after the heading of tools.md 7.4, its tool's name
     *  and its {@code <value>} cut. */
    private static String unwritable() {
        String tools;
        try {
            tools = Files.readString(Path.of("doc/tools.md"));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        String tool = "ymxs-json-to-csv: ";
        String value = "<value>";
        int at = tools.indexOf("**7.4**");
        int line = tools.indexOf("\n    " + tool, at);
        if (at < 0 || line < 0) {
            throw new IllegalStateException("tools.md 7.4 has no line of " + tool);
        }
        String said = tools.substring(line + 5, tools.indexOf('\n', line + 1));
        if (!said.endsWith(value)) {
            throw new IllegalStateException("tools.md 7.4's line ends other than " + value);
        }
        return said.substring(tool.length(), said.length() - value.length());
    }

    /** Where the Go tools are built, once for every test here. */
    private static @Nullable Path built;

    @BeforeAll
    static void buildTheGoTree() throws IOException, InterruptedException {
        Assumptions.assumeTrue(onThePath("go"), "no go on the path");
        Assumptions.assumeTrue(PipeTest.theToolsAreBuilt(), "the Java tools are not built");
        Path into = Files.createTempDirectory("ymxs-go");
        Process ran = new ProcessBuilder("go", "build", "-o", into + "/", "./cmd/...")
                .directory(Path.of("go").toFile())
                .redirectErrorStream(true)
                .start();
        String said = new String(ran.getInputStream().readAllBytes());
        assertEquals(0, ran.waitFor(), "the Go tree builds: " + said);
        built = into;
    }

    private static boolean onThePath(String tool) {
        try {
            return new ProcessBuilder(tool, "version").redirectErrorStream(true)
                    .start().waitFor() == 0;
        } catch (IOException | InterruptedException no) {
            return false;
        }
    }

    /** What one run came to. */
    private record Ran(int exit, byte[] out, String said) { }

    /** {@code tool} run on {@code in}, out of the tree {@code where} names. */
    private static Ran ran(Path where, String tool, byte[] in, String... flags)
            throws IOException, InterruptedException {
        Path input = Files.createTempFile("in", ".bin");
        Files.write(input, in);
        List<String> command = new ArrayList<>(List.of(where.resolve(tool).toString()));
        command.addAll(List.of(flags));
        Process ran = new ProcessBuilder(command).redirectInput(input.toFile()).start();
        byte[] out = ran.getInputStream().readAllBytes();
        String said = new String(ran.getErrorStream().readAllBytes());
        return new Ran(ran.waitFor(), out, said);
    }

    /** The same call in both trees, which must come to the same bytes. */
    private static byte[] both(String tool, byte[] in, String... flags) throws Exception {
        Ran java = ran(Path.of("bin"), tool, in, flags);
        Ran go = ran(built(), tool, in, flags);
        assertEquals(java.exit(), go.exit(), tool + " exits the same: " + java.said()
                + " | " + go.said());
        assertArrayEquals(java.out(), go.out(), tool + " writes the same bytes");
        assertEquals(java.said(), go.said(), tool + " reports the same");
        return java.out();
    }

    /** Text is UTF-8 in every locale (tools.md 1.7): the output and the
     *  report of a dump whose author has two accented letters, in the
     *  locale C, are those of any other locale in both trees. */
    @Test
    void aTextOutsideAsciiIsUtf8InTheLocaleC() throws Exception {
        Path input = Path.of("go/cases/input/ym6-texts.ym");
        byte[] want = both("ym-to-ymxs", Files.readAllBytes(input));
        for (Path where : List.of(Path.of("bin"), built())) {
            Path said = Files.createTempFile("said", ".txt");
            ProcessBuilder call = new ProcessBuilder(where.resolve("ym-to-ymxs").toString())
                    .redirectInput(input.toFile()).redirectError(said.toFile());
            call.environment().put("LC_ALL", "C");
            Process ran = call.start();
            byte[] out = ran.getInputStream().readAllBytes();
            assertEquals(0, ran.waitFor(), where + " exits with 0");
            assertArrayEquals(want, out, where + " writes the same bytes");
            assertTrue(Files.readString(said).contains("\u00e9t\u00e9"),
                    where + " reports the author: " + Files.readString(said));
        }
    }

    private static Path built() {
        Path where = built;
        if (where == null) {
            throw new IllegalStateException("the Go tools are not built");
        }
        return where;
    }

    private static byte[] file(String named) throws IOException {
        return Files.readAllBytes(Path.of(named));
    }

    @Test
    void aDumpReadsTheSameInBothTrees() throws Exception {
        byte[] dump = file("src/test/resources/packed.ym");
        byte[] json = both("ym-to-ymxs", dump);
        assertTrue(json.length > 0, "a dump converts");
        both("ym-to-ymxs", dump, "-r");
        both("ym-to-ymxs", dump, "-r2");
    }

    /** A dump of a square that starts, stops, bends and restarts at the row
     *  the tune repeats to: each operation sets the fields its timer keeps
     *  otherwise, the same in both trees (tools.md 9.1). */
    @Test
    void aDumpOfAnEffectReadsTheSameInBothTrees() throws Exception {
        byte[] dump = org.ymxs.ym.Dumps.lean().bytes();
        both("ym-to-ymxs", dump, "-r8");
        both("ym-to-ymxs", dump);
        both("ym-to-ymxs", dump, "-r");
    }

    /** The repeat option of ym-to-ymxs is the same in both trees (tools.md
     *  9.2, 9.3): a row of the dump repeats to it, a second option or a ROW
     *  that is no number of 0 to 2147483647 is a wrong call before the input
     *  is read, and a row past the last is a wrong call after it. */
    @Test
    void theFlagsOfYmToYmxsReadTheSameInBothTrees() throws Exception {
        byte[] dump = org.ymxs.ym.Dumps.looping(8, 3).bytes();
        for (List<String> one : List.of(List.of("3"), List.of("0", "-r0"),
                List.of("7", "-r7"), List.of("2", "-r+2"), List.of("null", "-r"))) {
            String json = new String(both("ym-to-ymxs", dump,
                    one.subList(1, one.size()).toArray(String[]::new)), StandardCharsets.UTF_8);
            assertTrue(json.contains("\"repeat\": " + one.get(0) + ","), one + ": " + json);
        }
        for (String row : List.of("8", "9", "2147483647")) {
            wrongInBothTrees("ym-to-ymxs", dump, 2, line("ym-to-ymxs: row <ROW>")
                    .substring("ym-to-ymxs: ".length()).replace("<ROW>", row)
                    .replace("<F - 1>", "7"), "-r" + row);
        }
        byte[] none = new byte[0];
        for (List<String> two : List.of(List.of("-r2", "-r"), List.of("-r", "-r2"),
                List.of("-r", "-r"), List.of("-r2", "-r2"))) {
            wrongInBothTrees("ym-to-ymxs", none, 2, line("ym-to-ymxs: X and Y")
                    .substring("ym-to-ymxs: ".length()).replace("X", two.get(0))
                    .replace("Y", two.get(1)), two.toArray(String[]::new));
        }
        for (String flag : List.of("-r2147483648", "-r99999999999", "-rx")) {
            wrongInBothTrees("ym-to-ymxs", none, 2, flag + " is not a row number", flag);
        }
        wrongInBothTrees("ym-to-ymxs", none, 2, "-rx is not a row number", "-r", "-rx");
        wrongInBothTrees("ym-to-ymxs", none, 1,
                "a header field declares 4 bytes and 0 are left", "-r9");
    }

    /** A loop frame past the last row is a clause of the progress line where
     *  no option selects the row, and the slots not read are one count
     *  (tools.md 9.4). */
    @Test
    void theProgressOfADumpIsTheSameInBothTrees() throws Exception {
        String start = "ym-to-ymxs: YM6! \"  a tune \" by \" a composer  \", 4 rows at 50 Hz,"
                + " 0 sources, timers [], 3 slots this does not read";
        String past = Files.readString(Path.of("doc/tools.md")).lines()
                .filter(one -> one.startsWith("- `, loop frame L ")).findFirst().orElseThrow()
                .replaceAll("^- `|`$", "").replace("frame L", "frame 4294967295");
        for (int loop : new int[] {0, -1}) {
            byte[] dump = org.ymxs.ym.Dumps.unread(loop).named("  a tune ", " a composer  ")
                    .bytes();
            for (String[] flags : new String[][] {{}, {"-r0"}, {"-r"}, {"-silent"}}) {
                String json = new String(both("ym-to-ymxs", dump, flags),
                        StandardCharsets.UTF_8);
                assertTrue(json.contains("\"title\": \"  a tune \""), json);
                assertTrue(json.contains("\"repeat\": " + (List.of(flags).contains("-r")
                        ? "null" : "0") + ","), json);
                assertEquals(List.of(flags).contains("-silent") ? ""
                        : start + (loop < 0 && flags.length == 0 ? past : ""),
                        ran(built(), "ym-to-ymxs", dump, flags).said().strip());
            }
        }
    }

    /** The shared cases of ym-to-ymxs pass in both trees: go/cases/check
     *  runs each through a command and compares the exit code, the output
     *  and the report (tools.md 11.4). */
    @Test
    void theSharedCasesPassInBothTrees() throws Exception {
        Process built = new ProcessBuilder("go", "build", "-o", built() + "/", "./cases/check")
                .directory(Path.of("go").toFile()).redirectErrorStream(true).start();
        String said = new String(built.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, built.waitFor(), said);
        for (Path tool : List.of(built().resolve("ym-to-ymxs"),
                Path.of("bin/ym-to-ymxs").toAbsolutePath())) {
            Process check = new ProcessBuilder(built().resolve("check").toString(),
                    tool.toString()).redirectErrorStream(true).start();
            String lines = new String(check.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8);
            assertEquals(0, check.waitFor(), tool + ":\n" + lines);
            assertTrue(lines.matches("check: \\d+ cases pass\n"), lines);
        }
    }

    /** The line of tools.md that begins with {@code start}, an indented one. */
    private static String line(String start) throws IOException {
        return Files.readString(Path.of("doc/tools.md")).lines()
                .filter(one -> one.startsWith("    " + start)).findFirst().orElseThrow()
                .strip();
    }

    /** Each name of the help flag writes the text of the tool and exits
     *  with 0, before any other argument is read (tools.md 3.8), and any
     *  other flag is the line of tools.md 3.2 or 9.2. */
    @Test
    void theHelpAndAWrongFlagAreTheSameInBothTrees() throws Exception {
        for (String tool : List.of("ym-to-ymxs", "ymxs-check", "ymxs-csv-to-json",
                "ymxs-json-to-csv", "ymxs-merge")) {
            for (List<String> flags : List.of(List.of("-help"), List.of("-h"),
                    List.of("-zz", "--help"))) {
                assertArrayEquals(Files.readAllBytes(Path.of("go/help", tool + ".txt")),
                        both(tool, new byte[0], flags.toArray(String[]::new)));
                assertEquals(0, ran(built(), tool, new byte[0],
                        flags.toArray(String[]::new)).exit());
            }
            both(tool, new byte[0], "-helpful");
            Ran wrong = ran(built(), tool, new byte[0], "-helpful");
            assertEquals(2, wrong.exit());
            assertEquals(tool.equals("ym-to-ymxs")
                    ? line("ym-to-ymxs: ym-to-ymxs reads").replace("\"X\"", "\"-helpful\"")
                    : line("<tool>: <tool> reads").replace("<tool>", tool),
                    wrong.said().strip());
        }
    }

    /** Every JSON tune of the documents, found rather than listed: a
     *  list is a place a tune added later is not. */
    private static List<Path> tunes() throws IOException {
        try (java.util.stream.Stream<Path> at = Files.list(Path.of("doc/tunes"))) {
            return at.filter(one -> one.toString().endsWith(".json")).sorted().toList();
        }
    }

    @Test
    void everyTuneOfTheDocumentsCrossesBothWaysTheSame() throws Exception {
        List<Path> tunes = tunes();
        assertTrue(tunes.size() >= 7, () -> "doc/tunes has " + tunes.size()
                + " tunes as JSON; the check is asleep");
        for (Path named : tunes) {
            byte[] json = file(named.toString());
            byte[] csv = both("ymxs-json-to-csv", json);
            both("ymxs-csv-to-json", csv);
            both("ymxs-check", json);
        }
    }

    /** A count of 1 is followed by the singular noun (tools.md 1.4): a
     *  tune of one row through the three tools that read a tune, and a
     *  YM3! dump of one frame, 14 zero bytes after the format, through
     *  ym-to-ymxs. */
    @Test
    void aCountOfOneIsSingularInBothTrees() throws Exception {
        byte[] json = file("doc/conformance/tunes/one-row.json");
        byte[] csv = both("ymxs-json-to-csv", json);
        both("ymxs-csv-to-json", csv);
        both("ymxs-check", json);
        byte[] dump = new byte[4 + 14];
        System.arraycopy("YM3!".getBytes(StandardCharsets.US_ASCII), 0, dump, 0, 4);
        both("ym-to-ymxs", dump);
        for (Ran run : List.of(ran(Path.of("bin"), "ymxs-json-to-csv", json),
                ran(Path.of("bin"), "ymxs-csv-to-json", csv),
                ran(Path.of("bin"), "ymxs-check", json))) {
            assertTrue(run.said().contains(": 1 tune, 1 row, "), run.said());
        }
        String read = ran(Path.of("bin"), "ym-to-ymxs", dump).said();
        assertTrue(read.contains(", 1 row at 50 Hz, 0 sources, timers []"), read);
    }

    /**
     * Values one tree read and the other reported, now reported by both: a
     * JSON {@code version}, {@code rows}, {@code rate} or {@code repeat}
     * outside 32 bits (json.md 1.4), a JSON {@code repeat} of -1 on a tune
     * or a source (SPEC.md 1.11), and a CSV {@code timerReset} or
     * {@code placeReset} cell other than 1 or empty (csv.md 3.9, 5.1).
     */
    @Test
    void aValueOneTreeReadIsOneLineInBothTrees() throws Exception {
        String json = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        String csv = new String(file("doc/tunes/example.csv"), StandardCharsets.UTF_8);
        String whole = ", and this form requires a whole number";
        String row = ", and this form requires a row number or null";
        String tuneRepeat = "\"repeat\": 0,\n";
        String sourceRepeat = "\"name\": \"square 13\", \"repeat\": 0,";
        String start = "0,1,8,50,60,1,1,";
        String retune = "1,,,50,61,,,";
        for (String each : List.of(tuneRepeat, sourceRepeat, "\"version\": " + Json.VERSION + ",",
                "\"rows\": 4,", "\"rate\": 50,")) {
            assertTrue(json.contains(each), "the example has " + each);
        }
        assertTrue(csv.contains(start) && csv.contains(retune), "the example starts and retunes");
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", json.replace("\"version\": " + Json.VERSION + ",",
                        "\"version\": 4294967300,"), "version is 4294967300" + whole),
                new Wrong("ymxs-check", json.replace("\"rows\": 4,",
                        "\"rows\": 4294967300,"), "rows is 4294967300" + whole),
                new Wrong("ymxs-check", json.replace("\"rate\": 50,",
                        "\"rate\": 4294967346,"), "rate is 4294967346" + whole),
                new Wrong("ymxs-check", json.replace(tuneRepeat,
                        "\"repeat\": 4294967296,\n"), "repeat is 4294967296" + row),
                new Wrong("ymxs-check", json.replace(sourceRepeat,
                        "\"name\": \"square 13\", \"repeat\": 4294967296,"),
                        "repeat is 4294967296" + row),
                new Wrong("ymxs-check", json.replace(tuneRepeat, "\"repeat\": -1,\n"),
                        "tune 1: the tune has 4 rows and repeats to row -1"),
                new Wrong("ymxs-check", json.replace(sourceRepeat,
                        "\"name\": \"square 13\", \"repeat\": -1,"),
                        "tune 1: row 0: Timer A: the source has 2 rows and repeats to row -1"),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,1,8,50,60,x,1,"),
                        "timerA timerReset at row 0 is x, and timerReset is 1 or empty"),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,1,8,50,60,1,0,"),
                        "timerA placeReset at row 0 is 0, and placeReset is 1 or empty"),
                new Wrong("ymxs-csv-to-json", csv.replace(retune, "1,,,50,61,yes,,"),
                        "timerA timerReset at row 1 is yes, and timerReset is 1 or empty"))) {
            wrongInBothTrees(wrong);
        }
    }

    @Test
    void severalTunesMergeTheSame() throws Exception {
        byte[] one = file("doc/tunes/circus.json");
        byte[] two = file("doc/tunes/digidrum.json");
        byte[] together = new byte[one.length + two.length];
        System.arraycopy(one, 0, together, 0, one.length);
        System.arraycopy(two, 0, together, one.length, two.length);
        byte[] merged = both("ymxs-merge", together);
        assertTrue(merged.length > one.length, "two tunes in one multi");
    }

    /** A tune of version 3 in CSV: one value a row, and R8 its target. */
    private static final String THREE_CSV = """
            ### multi
            format,version,tunes
            ymxs,3,1

            ### tune
            title,composer,writer,rate,rows,repeat
            ,,t,50,2,0

            ### source
            name,repeat
            a tone,0

            ### value
            row,value
            0,13
            1,0

            ### timerA
            row,shape,source,target,prescaler,count,timerReset,placeReset
            0,0,1,8,50,60,1,1
            """;

    /** The same tune in JSON. */
    private static final String THREE_JSON = """
            {"format":"ymxs","version":3,"tunes":[{"title":"","composer":"",
            "writer":"t","rate":50,"rows":2,"repeat":0,
            "sources":[{"name":"a tone","repeat":0,"values":[13,0]}],
            "timerA":{"shape":[0,-1],"target":[8,-1],"source":[1,-1],
            "prescaler":[50,-1],"count":[60,-1],"timerReset":[1,-1],"placeReset":[1,-1]}}]}
            """;

    /** One input of version 3 in another shape, and the line a tool
     *  reports for it. */
    private record Wrong(String tool, String in, String line) { }

    /**
     * A file of version 3 has one value a row in every source and a target
     * of 0 to 13 (json.md 2.4). Such a file reads the same in both trees, in
     * both forms, and a row of several values or a target above 13 is one
     * error of the form, the same line and exit in both trees (json.md 8.1,
     * csv.md 5.1).
     */
    @Test
    void aFileOfVersion3IsReadTheSameInBothTrees() throws Exception {
        both("ymxs-csv-to-json", THREE_CSV.getBytes());
        both("ymxs-check", THREE_JSON.getBytes());
        both("ymxs-json-to-csv", THREE_JSON.getBytes());
        String several = "source a tone has a row of several values, and version 3 has"
                + " one value a row";
        String target = "target 14, and version 3 reaches 0 to 13";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-csv-to-json", THREE_CSV.replace("row,value\n0,13\n1,0",
                        "row,value1,value2\n0,13,1\n1,0,1"), several),
                new Wrong("ymxs-csv-to-json", THREE_CSV.replace("0,0,1,8,", "0,0,1,14,"),
                        target),
                new Wrong("ymxs-check", THREE_JSON.replace("\"values\":[13,0]",
                        "\"values\":[[13,1],[0,1]]"), several),
                new Wrong("ymxs-check", THREE_JSON.replace("\"target\":[8,-1]",
                        "\"target\":[14,-1]"), target))) {
            wrongInBothTrees(wrong);
        }
    }

    /** A target outside 0 to 24 in a file of version 4, outside 0 to 27 in
     *  a file of version 10, and outside 0 to 30 in a file of this version,
     *  is one error of the form, the same line in both trees and both forms
     *  (json.md 8.1, csv.md 5.1). */
    @Test
    void aTargetOutside0To24IsOneLineInBothTrees() throws Exception {
        String four = "target 30, and version 4 reaches 0 to 24";
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", THREE_CSV
                .replace("ymxs,3,1", "ymxs,4,1").replace("0,0,1,8,", "0,0,1,30,"), four));
        wrongInBothTrees(new Wrong("ymxs-check", THREE_JSON
                .replace("\"version\":3", "\"version\":4")
                .replace("\"target\":[8,-1]", "\"target\":[30,-1]"), four));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", THREE_CSV
                .replace("ymxs,3,1", "ymxs,4,1").replace("0,0,1,8,", "0,0,1,25,"),
                "target 25, and version 4 reaches 0 to 24"));
        String kit = new String(file("doc/conformance/tunes/sync.json"), StandardCharsets.UTF_8);
        wrongInBothTrees(new Wrong("ymxs-check", kit.replace(
                "\"target\": [-1,25,-1,-1,-1,-1,-1,-1],",
                "\"target\": [-1,28,-1,-1,-1,-1,-1,-1],"),
                "target 28, and version 10 reaches 0 to 27"));
        String thirteen = new String(both("ymxs-json-to-csv", kit.getBytes()),
                StandardCharsets.UTF_8);
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", thirteen.replace("\n1,0,25,4,",
                "\n1,0,31,4,"), "no target 31: a tune reaches 0 to 30"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables(thirteen, 12).replace(
                "\n1,0,25,", "\n1,0,30,"), "target 30, and version 12 reaches 0 to 27"));
    }

    /**
     * A deferred start reads the same in both trees (SPEC.md 3.5): the
     * check of {@code doc/tunes/deferred.json} with R8 set at rows 5 and 6
     * reports the square's run to row 6 by the reckoning and the fall's
     * from there (6.3, 6.4); a reader skips the {@code deferred} column of
     * a file of version 4, and a start of version 12 without it is one
     * error of the form (json.md 2.4, 8.1; csv.md 5.2).
     */
    @Test
    void aDeferredStartReadsTheSameInBothTrees() throws Exception {
        String json = new String(file("doc/tunes/deferred.json"), StandardCharsets.UTF_8);
        String csv = new String(both("ymxs-json-to-csv", json.getBytes()),
                StandardCharsets.UTF_8);
        String r7 = "\"r7\": [62,-7]";
        String deferred = "\"deferred\": [-4,1,-3]";
        String cells = ",placeReset,deferred,mapping,first,last,stop\n";
        assertTrue(json.contains(r7) && json.contains(deferred) && csv.contains(cells),
                "the example sets R7 alone and defers the start at row 4");
        byte[] sets = json.replace(r7, r7 + ",\n        \"r8\": [-5,12,12,-1]")
                .getBytes();
        both("ymxs-check", sets);
        String said = ran(Path.of("bin"), "ymxs-check", sets).said();
        String reckoned = ", which rests on how long a source that plays once runs,"
                + " reckoned from its rate";
        assertTrue(said.contains("row 5: Timer A runs on R8, and this row sets it" + reckoned)
                && said.contains("row 6: Timer A runs on R8, and this row sets it" + reckoned),
                said);
        both("ymxs-check", shaped(json, 4).getBytes());
        both("ymxs-csv-to-json", tables(csv, 4).getBytes());
        wrongInBothTrees(new Wrong("ymxs-check", shaped(json, SHAPES, "deferred"),
                "Timer A has no \"deferred\" column"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables(csv, SHAPES, "deferred"),
                "true or false is \"\", and this form requires a whole number"));
    }

    /**
     * A cut outside its source, a recut that ends before it begins and a
     * recut read against the source of a start on its timer are errors of
     * the structure, the same lines in both trees in the order of SPEC.md
     * 1.12: {@code doc/tunes/cut.json} with the cut of its start ending at
     * row 40 of 32, the recut of row 1 from row 17 to row 2 and the recut
     * of row 2 ending at row 33, in JSON and in CSV. With a stop before its
     * last change of the cut, the change sets the values its timer keeps,
     * and the check reports the stop after it alone in both trees (SPEC.md
     * 6.5).
     */
    @Test
    void theCutsOfATuneReadTheSameInBothTrees() throws Exception {
        String json = new String(file("doc/tunes/cut.json"), StandardCharsets.UTF_8);
        String csv = new String(both("ymxs-json-to-csv", json.getBytes()),
                StandardCharsets.UTF_8);
        String stop = "\"stop\": [-11,1]";
        String first = "\"first\": [0,2,4,6,8,10,12,14,16,16,20,-1],";
        String last = "\"last\": [15,17,19,21,23,25,27,29,31,23,23,-1],";
        String cells = "0,1,8,4,40,1,1,,r8:0,0,15,\n1,,,,,,,,,2,17,\n2,,,,,,,,,4,19,\n";
        for (String each : List.of(stop, first, last)) {
            assertTrue(json.contains(each), "the tune has " + each);
        }
        assertTrue(csv.contains(cells), "the tables have " + cells);
        String lines = "tune 1: row 0: Timer A: the source has 32 rows and the cut ends at row 40\n"
                + "tune 1: row 1: Timer A: a cut of rows 17 to 2: a cut ends at or after the row"
                + " it begins at\n"
                + "tune 1: row 2: Timer A: start of row 0: the source has 32 rows and the cut"
                + " ends at row 33";
        wrongInBothTrees(new Wrong("ymxs-check", json
                .replace(first, "\"first\": [0,17,4,6,8,10,12,14,16,16,20,-1],")
                .replace(last, "\"last\": [40,2,33,21,23,25,27,29,31,23,23,-1],"), lines));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", csv.replace(cells,
                "0,1,8,4,40,1,1,,r8:0,0,40,\n1,,,,,,,,,17,2,\n2,,,,,,,,,4,33,\n"), lines));
        byte[] idle = json.replace(stop, "\"stop\": [-9,1,-1,1]")
                .replace(first, "\"first\": [0,2,4,6,8,10,12,14,16,-1,20,-1],")
                .replace(last, "\"last\": [15,17,19,21,23,25,27,29,31,-1,23,-1],").getBytes();
        both("ymxs-check", idle);
        String said = ran(Path.of("bin"), "ymxs-check", idle).said();
        assertTrue(said.contains("ymxs-check: warning: row 11: Timer A stops an effect this"
                + " timer has not started\nymxs-check: 1 warning\n"), said);
    }

    /**
     * Copy from frame reads the same in both trees (SPEC.md 3.8): the kit's
     * {@code copy-from-frame.json} to CSV and back and through the check;
     * its errors of the structure with a frame value above the last key of
     * its transformation, an entry above the most of the register and a
     * change of the cut outside row 0 (1.11, 3.8.4); the rule 4 lines of a
     * start before
     * the rows set its registers (6.5); and source 0 in a file of version 8,
     * one error of the form in JSON and in CSV (json.md 2.4, 8.1; csv.md
     * 3.10, 5.1).
     */
    @Test
    void copyFromFrameReadsTheSameInBothTrees() throws Exception {
        byte[] kit = file("doc/conformance/tunes/copy-from-frame.json");
        String csv = new String(both("ymxs-json-to-csv", kit), StandardCharsets.UTF_8);
        String json = new String(both("ymxs-csv-to-json", csv.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        both("ymxs-check", kit);
        String entries = "\"entries\": [0,0,1,2,2,3,4,4,5,6,6,7,8,8,9,10]";
        String r9 = "\"r9\": [15,-1,12,-3]";
        String last = "\"last\": [-1,0,-1,0,-2]";
        String target = "\"target\": [13,-4,21]";
        for (String each : List.of(entries, r9, last, target, "\"version\": " + Json.VERSION)) {
            assertTrue(json.contains(each), "the tune has " + each);
        }
        assertTrue(csv.contains("ymxs," + Json.VERSION + ",1")
                && csv.contains("1,0,18,4,200,1,1,,r2:0 r3:0 r9:1,0,0,\n"),
                "the tables start copy from frame on setVoiceB as source 0");
        wrongInBothTrees(new Wrong("ymxs-check", json
                .replace(entries, "\"entries\": [0,0,1,2,2,3,4,4,5,6,6,7,8,8,9,40]")
                .replace(r9, "\"r9\": [15,-1,20,-3]")
                .replace(last, "\"last\": [-1,0,-1,1,-2]"),
                "tune 1: row 1: Timer D: row 2 sets R9 to 20, which copy from frame on"
                        + " setVoiceB reads, and a key is 0 to 15\n"
                        + "tune 1: row 1: Timer D: row 0 sets R9 to 15, which maps to 40 on"
                        + " setVoiceB, and the target is 0 to 31\n"
                        + "tune 1: row 3: Timer D: start of row 1: the source has 1 rows and the"
                        + " cut ends at row 1"));
        byte[] early = json.replace(target, "\"target\": [16,-4,21]").getBytes();
        both("ymxs-check", early);
        String said = ran(Path.of("bin"), "ymxs-check", early).said();
        String before = "warning: row 0: Timer A starts copy from frame on setToneC before a row"
                + " sets ";
        int four = said.indexOf(before + "R4: its frame value is 0\n");
        int five = said.indexOf(before + "R5: its frame value is 0\n");
        assertTrue(four >= 0 && five > four, said);
        wrongInBothTrees(new Wrong("ymxs-check", shaped(json, 8),
                "row 0 starts source 0, and the tune runs 1"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables(csv, 8),
                "row 0 starts source 0, and the tune runs 1"));
    }

    /** A row's syncs and the targets of a sync, the kit's tune of them: the
     *  two trees cross the forms and check it to the same bytes, and report
     *  the same line for each error of the forms (json.md 2.4, 5.4, csv.md
     *  3.8, SPEC.md 3.9). */
    @Test
    void aSyncReadsTheSameInBothTrees() throws Exception {
        byte[] kit = file("doc/conformance/tunes/sync.json");
        String csv = new String(both("ymxs-json-to-csv", kit), StandardCharsets.UTF_8);
        String json = new String(both("ymxs-csv-to-json", csv.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        both("ymxs-check", kit);
        String a = "\"a\": [1,0,0,0,0,1,1,0],";
        String zero = "0,200,1,100,0,50,2,,56,15,15,15,,,,1,1,1\n";
        assertTrue(json.contains(a) && json.contains("\"target\": [-1,25,-6],"), json);
        assertTrue(csv.contains(",r13,syncA,syncB,syncC\n" + zero), csv);
        wrongInBothTrees(new Wrong("ymxs-check", shaped(json, 9),
                "syncs, and version 9 has no syncs"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json",
                csv.replace("ymxs," + Json.VERSION + ",1", "ymxs,9,1"),
                "syncA, and version 9 has no syncs"));
        wrongInBothTrees(new Wrong("ymxs-check", json.replace(a,
                "\"a\": [1,0,0,0,0,1,1,2],"), "syncs a at row 7 is 2, and a sync is 0 or 1"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", csv.replace(zero,
                "0,200,1,100,0,50,2,,56,15,15,15,,,,1,1,3\n"),
                "syncC at row 0 is 3, and a sync is 1 or empty"));
    }

    /** A row's sync lengths, the kit's tune of them at version 12: the two
     *  trees read it as the lengths its rows set, cross the forms and check
     *  it to the same bytes, and report the same line for each error of the
     *  forms and of a sync length outside 1 to 16 (json.md 2.4, 5.5, csv.md
     *  3.7, SPEC.md 1.11). */
    @Test
    void aSyncLengthReadsTheSameInBothTrees() throws Exception {
        byte[] kit = file("doc/conformance/tunes/sync-steps.json");
        String csv = new String(both("ymxs-json-to-csv", kit), StandardCharsets.UTF_8);
        String json = new String(both("ymxs-csv-to-json", csv.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        both("ymxs-check", kit);
        assertEquals(new String(both("ymxs-merge", kit), StandardCharsets.UTF_8), json,
                "the kit's tune crosses the forms and back as the JSON of this version");
        String a = "\"a\": [-1,2,8,1,3,1,-2],";
        String four = "4,,,,,,,,,,,,,,,1,1,3,16,\n";
        assertTrue(json.contains("\"syncSteps\": {") && json.contains(a), json);
        assertTrue(csv.contains(",r13,syncB,syncC,syncStepsA,syncStepsB,syncStepsC\n") &&
                csv.contains(four), csv);
        wrongInBothTrees(new Wrong("ymxs-check", shaped(json, 11),
                "syncSteps, and version 11 has no sync lengths"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json",
                csv.replace("ymxs," + Json.VERSION + ",1", "ymxs,11,1"),
                "syncStepsA, and version 11 has no sync lengths"));
        wrongInBothTrees(new Wrong("ymxs-check", json.replace(a,
                "\"a\": [-1,2,8,1,3,1,-1,17],"),
                "tune 1: row 7: a sync length of 17 for voice A: a sync is 1 to 16 steps"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", csv.replace(four,
                "4,,,,,,,,,,,,,,,1,1,x,8,\n"),
                "syncStepsA is \"x\", and this form requires a whole number"));
        // the repeat row sets the length where it differs from the last
        // row's, so the loop syncs as the first pass does (json.md 5.5)
        String looped = new String(both("ymxs-merge", new String(kit, StandardCharsets.UTF_8)
                .replace("\"a\": [1,2,8,1,3,1,1,1],", "\"a\": [1,2,8,1,3,1,1,5],")
                .getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        assertTrue(looped.contains("\"a\": [1,2,8,1,3,1,-1,5],"), looped);
    }

    /** A row's claims and restores, the kit's tune of them: the two trees
     *  cross the forms and check it to the same bytes, and report the same
     *  line for each error of the forms and of the structure (json.md 2.4,
     *  6.2, csv.md 3.10, SPEC.md 1.11). */
    @Test
    void aClaimAndARestoreReadTheSameInBothTrees() throws Exception {
        byte[] kit = file("doc/conformance/tunes/claims.json");
        String csv = new String(both("ymxs-json-to-csv", kit), StandardCharsets.UTF_8);
        String json = new String(both("ymxs-csv-to-json", csv.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        both("ymxs-check", kit);
        assertEquals(new String(both("ymxs-merge", kit), StandardCharsets.UTF_8), json,
                "the kit's tune crosses the forms and back as the JSON of this version");
        String claim = "\"claimRestore\": [-1,1,-1,2,-1,1]";
        String within = "\"claimRestore\": [-2,3,-3]";
        String one = "1,1,8,64,100,1,1,,,,,,1\n";
        assertTrue(json.contains(claim) && json.contains(within), json);
        assertTrue(csv.contains(",last,stop,claimRestore\n") && csv.contains(one), csv);
        wrongInBothTrees(new Wrong("ymxs-check", json.replace("\"version\": "
                + Json.VERSION, "\"version\": 13"), "timerC claimRestore, and version 13 has no"
                + " claims"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json",
                csv.replace("ymxs," + Json.VERSION + ",1", "ymxs,13,1"),
                "timerC claimRestore, and version 13 has no claims"));
        wrongInBothTrees(new Wrong("ymxs-check", json.replace(claim,
                "\"claimRestore\": [-1,1,-1,2,-1,0]"),
                "timerC claimRestore at row 5 is 0, and claimRestore is 1, 2, 3 or -1"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", csv.replace(one,
                "1,1,8,64,100,1,1,,,,,,4\n"),
                "timerC claimRestore at row 1 is 4, and claimRestore is 1, 2, 3 or empty"));
        wrongInBothTrees(new Wrong("ymxs-check", json.replace(claim,
                "\"claimRestore\": [1,1,-1,2,-1,1]"),
                "tune 1: row 1: Timer C: a claim of a timer the tune has already"));
        wrongInBothTrees(new Wrong("ymxs-check", json.replace(within,
                "\"claimRestore\": [-2,1,-3]"),
                "tune 1: the tune has Timer D after the last row, and the host before the"
                        + " repeat row"));
        aFileOfVersion14ReadsTheSameInBothTrees(json, csv);
    }

    /** The kit's tune of claims at version 14, a {@code claim} and a {@code
     *  restore} column a timer: the two trees read it in both forms as
     *  {@code json}, the tune at this version, and report the same line for
     *  each column of the other version (json.md 2.4, csv.md 3.10). */
    private static void aFileOfVersion14ReadsTheSameInBothTrees(String json, String csv)
            throws Exception {
        String columns = "\"claim\": [-1,1,-3,1],\n        \"restore\": [-3,1,-2]";
        String fourteen = json.replace("\"version\": " + Json.VERSION, "\"version\": 14")
                .replace("\"claimRestore\": [-1,1,-1,2,-1,1]", columns)
                .replace("\"claimRestore\": [-2,3,-3]",
                        "\"claim\": [-2,1,-3],\n        \"restore\": [-2,1,-3]");
        String tables = csv.replace("ymxs," + Json.VERSION + ",1", "ymxs,14,1")
                .replace("stop,claimRestore\n", "stop,claim,restore\n")
                .replace("1,1,8,64,100,1,1,,,,,,1\n", "1,1,8,64,100,1,1,,,,,,1,\n")
                .replace("3,,,,,,,,,,,1,2\n", "3,,,,,,,,,,,1,,1\n")
                .replace("5,1,,,,,,,,,,,1\n", "5,1,,,,,,,,,,,1,\n")
                .replace("2,1,10,50,120,1,1,,,,,,3\n", "2,1,10,50,120,1,1,,,,,,1,1\n");
        assertFalse(fourteen.contains("claimRestore") || tables.contains("claimRestore"),
                fourteen + tables);
        assertEquals(json, new String(both("ymxs-merge",
                fourteen.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8));
        assertEquals(json, new String(both("ymxs-csv-to-json",
                tables.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8));
        wrongInBothTrees(new Wrong("ymxs-check", fourteen.replace("\"version\": 14",
                "\"version\": 15"), "timerC claim, and version 15 has claimRestore"));
        wrongInBothTrees(new Wrong("ymxs-check", fourteen.replace("\"version\": 14",
                "\"version\": 15").replace("\"claim\": [-1,1,-3,1],\n", ""),
                "timerC restore, and version 15 has claimRestore"));
        wrongInBothTrees(new Wrong("ymxs-check", json.replace("\"version\": " + Json.VERSION,
                "\"version\": 14"),
                "timerC claimRestore, and version 14 has claim and restore"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables.replace("ymxs,14,1",
                "ymxs,15,1"), "timerC claim, and version 15 has claimRestore"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables.replace("ymxs,14,1",
                "ymxs,15,1").replace("stop,claim,restore\n", "stop,other,restore\n"),
                "timerC restore, and version 15 has claimRestore"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", csv.replace("ymxs," + Json.VERSION
                + ",1", "ymxs,14,1"),
                "timerC claimRestore, and version 14 has claim and restore"));
    }

    /** A file of version 11, the kit's tune of even syncs: the two trees read
     *  each even sync as a sync length of 2 in both forms, write the tune
     *  at this version to the same bytes, and report the same line for each
     *  error of the forms (json.md 2.4, csv.md 3.10). */
    @Test
    void anEvenSyncOfVersionElevenReadsTheSameInBothTrees() throws Exception {
        byte[] kit = file("doc/conformance/tunes/even-syncs.json");
        String eleven = new String(kit, StandardCharsets.UTF_8);
        String csv = new String(both("ymxs-json-to-csv", kit), StandardCharsets.UTF_8);
        String json = new String(both("ymxs-csv-to-json", csv.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        both("ymxs-check", kit);
        assertTrue(json.contains("\"a\": [-2,2,-1,1,-3],")
                && !json.contains("evenSyncs"), json);
        String tables = tables(csv, 11)
                .replace("syncStepsA,syncStepsB,syncStepsC", "evenSyncA,evenSyncB,evenSyncC")
                .replace("\n2,,,,,,,,,,,,,,,,,2,,\n", "\n2,,,,,,,,,,,,,,,,,1,,\n")
                .replace("\n3,190,,,,,,,,,,,,,,,,,,\n", "\n3,190,,,,,,,,,,,,,,,,1,,\n")
                .replace("\n4,,,,,,,,,,,,,,,1,,1,2,\n", "\n4,,,,,,,,,,,,,,,1,,,1,\n")
                .replace("\n5,,,,,,,,,,,,,,,,1,,1,\n", "\n5,,,,,,,,,,,,,,,,1,,,\n")
                .replace("\n6,,,,,,,,,,,,,,,,,,,2\n", "\n6,,,,,,,,,,,,,,,,,,,1\n")
                .replace("\n7,,,,,,,,,,,,,,,,,,,1\n", "\n");
        assertEquals(json, new String(both("ymxs-csv-to-json",
                tables.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8),
                "the tables of version 11 read as the file of version 11");
        wrongInBothTrees(new Wrong("ymxs-check", eleven.replace("\"version\": 11",
                "\"version\": " + Json.VERSION),
                "evenSyncs, and version " + Json.VERSION + " has no even syncs"));
        wrongInBothTrees(new Wrong("ymxs-check", eleven.replace("\"version\": 11",
                "\"version\": 10"), "evenSyncs, and version 10 has no even syncs"));
        wrongInBothTrees(new Wrong("ymxs-check", eleven.replace("\"a\": [0,0,1,1,0,0,0,0],",
                "\"a\": [0,0,1,1,0,0,0,2],"),
                "evenSyncs a at row 7 is 2, and an even sync is 0 or 1"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables.replace("ymxs,11,1",
                "ymxs," + Json.VERSION + ",1"),
                "evenSyncA, and version " + Json.VERSION + " has no even syncs"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables.replace(
                "\n4,,,,,,,,,,,,,,,1,,,1,\n", "\n4,,,,,,,,,,,,,,,1,,,3,\n"),
                "evenSyncB at row 4 is 3, and an even sync is 1 or empty"));
    }

    /** The first {@code entries} entries of {@code half}, entry k the key
     *  k divided by 2, separated by commas. */
    private static String halves(int entries) {
        StringBuilder out = new StringBuilder();
        for (int key = 0; key < entries; key++) {
            out.append(key > 0 ? "," : "").append(key / 2);
        }
        return out.toString();
    }

    /** A tune of version 7 in JSON: two rows, a square on R8 started at
     *  row 0 through transformation 1, {@code half} of 256 entries, and
     *  remapped at row 1 through the mapping of no parts. */
    private static final String SEVEN_JSON = """
            {"format":"ymxs","version":7,"tunes":[{"title":"","composer":"",
            "writer":"t","rate":50,"rows":2,"repeat":0,
            "sources":[{"name":"a tone","repeat":0,"values":[13,0]}],
            "transformations":[{"name":"half","entries":[HALVES]}],
            "timerA":{"shape":[0,3],"target":[8,-1],"source":[1,-1],
            "prescaler":[50,-1],"count":[60,-1],"timerReset":[1,-1],"placeReset":[1,-1],
            "deferred":[0,-1],"mapping":[[1],0]}}]}
            """.replace("HALVES", halves(256));

    /**
     * A tune through transformations reads the same in both trees:
     * {@code doc/tunes/fade.json} and the kit's {@code transformations.json}
     * through the check, to CSV and back, and the two through ymxs-merge
     * (SPEC.md 3.6; json.md 3.7, 6.7; csv.md 3.9, 3.11). The kit's file
     * lists its transformations in another order than json.md 6.9, for a
     * file of version 12 or before, numbers them, and the JSON written back
     * lists them in that number order (json.md 3.4). A transformation of the empty name crosses to CSV as a row
     * line of {@code ""} and back (csv.md 2.5, 6.4).
     */
    @Test
    void aTuneThroughTransformationsReadsTheSameInBothTrees() throws Exception {
        byte[] fade = file("doc/tunes/fade.json");
        byte[] kit = file("doc/conformance/tunes/transformations.json");
        for (byte[] json : List.of(fade, kit)) {
            both("ymxs-check", json);
            byte[] csv = both("ymxs-json-to-csv", json);
            assertTrue(new String(csv, StandardCharsets.UTF_8)
                    .contains("\n### transformation\nname\nV15\n"), "the CSV opens V15");
            byte[] back = both("ymxs-csv-to-json", csv);
            assertArrayEquals(both("ymxs-merge", json), back, "the JSON through CSV is the"
                    + " JSON written again");
        }
        assertArrayEquals(fade, both("ymxs-csv-to-json", both("ymxs-json-to-csv", fade)),
                "fade.json crosses to CSV and back byte for byte");
        String renumbered = new String(both("ymxs-merge", kit), StandardCharsets.UTF_8);
        assertTrue(renumbered.indexOf("\"name\": \"V15\"") < renumbered.indexOf(
                "\"name\": \"V0\""), "V15 is transformation 1 by first use: " + renumbered);
        byte[] together = new byte[fade.length + kit.length];
        System.arraycopy(fade, 0, together, 0, fade.length);
        System.arraycopy(kit, 0, together, fade.length, kit.length);
        both("ymxs-merge", together);

        String nameless = SEVEN_JSON.replace("\"name\":\"half\"", "\"name\":\"\"");
        byte[] csv = both("ymxs-json-to-csv", nameless.getBytes(StandardCharsets.UTF_8));
        assertTrue(new String(csv, StandardCharsets.UTF_8)
                .contains("### transformation\nname\n\"\"\n"), "the empty name is \"\"");
        assertArrayEquals(csv, both("ymxs-json-to-csv", both("ymxs-csv-to-json", csv)),
                "the CSV crosses to JSON and back byte for byte");
    }

    /**
     * Each condition of json.md 8.1 that version 7 adds is one line in
     * both trees, X the value as JSON text, each number in it as written
     * in the file; and a reader skips the transformations and the mapping
     * column of a file of version 6 (json.md 2.4). A transformation name
     * with a line feed, and one with a carriage return, is the one line of
     * tools.md 7.4, the line feed written as the two characters {@code \n}
     * and the carriage return as {@code \r}.
     */
    @Test
    void eachErrorOfTheJsonFormOfVersion7IsOneLineInBothTrees() throws Exception {
        String json = SEVEN_JSON;
        both("ymxs-check", json.getBytes(StandardCharsets.UTF_8));
        String transformations = "\"transformations\":[{\"name\":\"half\",\"entries\":["
                + halves(256) + "]}],";
        String other = "{\"name\":\"other\",\"entries\":[" + halves(256) + "]}";
        String sources = "\"sources\":[{\"name\":\"a tone\",\"repeat\":0,\"values\":[13,0]}";
        String entries = "\"entries\":[0,0,1,";
        String mapping = "\"mapping\":[[1],0]";
        String shape = "\"shape\":[0,3]";
        for (String each : List.of(transformations, sources, entries, mapping, shape)) {
            assertTrue(json.contains(each), "the tune has " + each);
        }
        assertTrue(both("ymxs-check", json.replace("\"version\":7", "\"version\":6")
                .replace(shape, "\"shape\":[0,-1]").replace(entries, "\"entries\":[\"x\",")
                .replace(mapping, "\"mapping\":\"x\"").getBytes(StandardCharsets.UTF_8))
                .length > 0, "a reader skips the transformations and the mapping column of a"
                + " file of version 6");
        String array = ", and this form requires an array";
        String requires = ", and this form requires 0 or an array of whole numbers";
        String identity = ", and a mapping of the identity in every part is 0";
        String unused = "transformation 2, other, is used by no row, and a transformation a"
                + " tune does not map through is dropped where this form is read";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", json.replace("\"version\":7", "\"version\":16"),
                        "version 16, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14 or 15"),
                new Wrong("ymxs-check", json.replace(transformations, ""),
                        "transformations is null" + array),
                new Wrong("ymxs-check", json.replace(transformations,
                        "\"transformations\":{\"a\": 1.50},"),
                        "transformations is {\"a\":1.50}" + array),
                new Wrong("ymxs-check", json.replace(transformations,
                        "\"transformations\":[5],"), "entries is null" + array),
                new Wrong("ymxs-check", json.replace(transformations,
                        "\"transformations\":[{\"name\":\"half\",\"entries\":\"x\"}],"),
                        "entries is \"x\"" + array),
                new Wrong("ymxs-check", json.replace("\"name\":\"half\",", ""),
                        "name is null, and this form requires a text"),
                new Wrong("ymxs-check", json.replace(entries, "\"entries\":[0,1e1,1,"),
                        "half at entry 1 is 1e1, and this form requires a whole number"),
                new Wrong("ymxs-check", json.replace("\"version\":7", "\"version\":6"),
                        "row 1 sets shape 3 on Timer A, and a shape is -1, 0, 1 or 2"),
                new Wrong("ymxs-check", json.replace(shape, "\"shape\":[0,4]"),
                        "row 1 sets shape 4 on Timer A, and a shape is -1, 0, 1, 2 or 3"),
                new Wrong("ymxs-check", json.replace("," + mapping, ""),
                        "Timer A has no \"mapping\" column"),
                new Wrong("ymxs-check", json.replace(mapping, "\"mapping\":0"),
                        "Timer A's mapping is 0, and this form requires a column"),
                new Wrong("ymxs-check", json.replace(mapping, "\"mapping\":[[1]]"),
                        "Timer A's mapping is 1 values long, and the tune has 2 rows"),
                new Wrong("ymxs-check", json.replace(mapping, "\"mapping\":[[1, 1.50],0]"),
                        "Timer A's mapping at row 0 is [1,1.50]" + requires),
                new Wrong("ymxs-check", json.replace(mapping, "\"mapping\":[[1],\"x\"]"),
                        "Timer A's mapping at row 1 is \"x\"" + requires),
                new Wrong("ymxs-check", json.replace(mapping, "\"mapping\":[[],0]"),
                        "Timer A's mapping at row 0 is []" + identity),
                new Wrong("ymxs-check", json.replace(mapping, "\"mapping\":[[1],[-0, 0]]"),
                        "Timer A's mapping at row 1 is [-0,0]" + identity),
                new Wrong("ymxs-check", json.replace(mapping, "\"mapping\":[[2],0]"),
                        "row 0 maps through transformation 2, and the tune has 1"),
                new Wrong("ymxs-check", json.replace(transformations,
                        transformations.replace("]}],", "]}," + other + "],")), unused),
                new Wrong("ymxs-check", json.replace(sources, sources
                        + ",{\"name\":\"idle\",\"values\":[1]}").replace(transformations,
                        transformations.replace("]}],", "]}," + other + "],")),
                        "source 2, idle, is started by no row, and a source a tune does not"
                                + " run is dropped where this form is read\n" + unused),
                new Wrong("ymxs-json-to-csv", json.replace("\"name\":\"half\"",
                        "\"name\":\"ha\\nlf\""), UNWRITABLE + "ha\\nlf"),
                new Wrong("ymxs-json-to-csv", json.replace("\"name\":\"half\"",
                        "\"name\":\"ha\\rlf\""), UNWRITABLE + "ha\\rlf"))) {
            wrongInBothTrees(wrong);
        }
    }

    /** The {@code transformations} of {@code SEVEN_JSON}, one
     *  transformation named {@code name} of the entries {@code entries}. */
    private static String transformation(String name, String entries) {
        return "\"transformations\":[{\"name\":\"" + name + "\",\"entries\":[" + entries
                + "]}],";
    }

    /**
     * Compares structure errors across both trees (SPEC.md 1.11, 1.12):
     * invalid transformation sizes and entries, keys beyond the last
     * entry, mapped values beyond register limits, and remaps before or
     * after their starts; and a mapping of another number of parts than a
     * target of its timer reads, an error of the form of a file of version
     * 7, the first in row order.
     *
     * <p>Dependent key checks are skipped after an invalid entry count.
     * Start key errors precede mapped-value errors; remap values are
     * reported once per connection, in row order, with the start-row
     * prefix. Valid tables include 255 entries and two differently
     * sized tables under one name.
     */
    @Test
    void eachErrorOfTheStructureOfVersion7IsOneLineInBothTrees() throws Exception {
        String json = SEVEN_JSON;
        String entries = "\"entries\":[0,0,1,1,2,";
        String values = "\"values\":[13,0]";
        String mapping = "\"mapping\":[[1],0]";
        String timer = "\"timerA\":{\"shape\":[0,3],\"target\":[8,-1],\"source\":[1,-1],\n"
                + "\"prescaler\":[50,-1],\"count\":[60,-1],\"timerReset\":[1,-1],"
                + "\"placeReset\":[1,-1],\n\"deferred\":[0,-1],\"mapping\":[[1],0]}";
        String half = transformation("half", halves(256));
        for (String each : List.of(entries, values, mapping, timer, half)) {
            assertTrue(json.contains(each), "the tune has " + each);
        }
        String sixteen = json.replace(half, transformation("half", halves(16)));
        String remapped = "\"mapping\":[[1],[1]]";
        String twice = json.replace(values, "\"values\":[300,0]").replace(mapping, remapped);
        String before = "\"timerA\":{\"shape\":[3,0],\"target\":[-1,8],\"source\":[-1,1],"
                + "\"prescaler\":[-1,50],\"count\":[-1,60],\"timerReset\":[-1,1],"
                + "\"placeReset\":[-1,1],\"deferred\":[-1,0],";
        StringBuilder up = new StringBuilder();
        for (int key = 0; key < 16; key++) {
            up.append(key > 0 ? "," : "").append(key + 40);
        }
        String at0 = "tune 1: row 0: Timer A: ";
        String at1 = "tune 1: row 1: Timer A: ";
        String remap0 = at0 + "start of row 1: ";
        String remap1 = at1 + "start of row 0: ";
        String counted = "tune 1: transformation 1, half: the transformation has ";
        String most = ", and the target is 0 to 31";
        String parts = "a mapping of 2 parts on setR8, which reads 1";
        String key15 = "a source on setR8 whose row 0 is 16, and a key is 0 to 15";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", json.replace(entries, "\"entries\":[0,1,300,2,"),
                        "tune 1: transformation 1, half: entry 2 is 300, and an entry is 0 to"
                                + " 255"),
                new Wrong("ymxs-check", twice.replace(half,
                        transformation("half", halves(256) + ",300")),
                        counted + "257 entries, and a transformation has 1 to 256\n"
                                + "tune 1: transformation 1, half: entry 256 is 300, and an"
                                + " entry is 0 to 255"),
                new Wrong("ymxs-check", twice.replace(half, transformation("half", "")),
                        counted + "0 entries, and a transformation has 1 to 256"),
                new Wrong("ymxs-check", json.replace(values, "\"values\":[300,0]"),
                        at0 + "a source on setR8 whose row 0 is 300, and a key is 0 to 255\n"
                                + remap1 + "value 0 of row 0 maps to 300 on setR8" + most),
                new Wrong("ymxs-check", sixteen.replace(values, "\"values\":[16,0]"),
                        at0 + key15),
                new Wrong("ymxs-check", sixteen.replace(values, "\"values\":[16,0]")
                        .replace(mapping, "\"mapping\":[0,[1]]"), remap1 + key15),
                new Wrong("ymxs-check", sixteen.replace(values, "\"values\":[16,0]")
                        .replace(timer, before + mapping + "}"), remap0 + key15),
                new Wrong("ymxs-check", json.replace(half, transformation("up", up.toString()))
                        .replace(values, "\"values\":[0,16]")
                        .replace(mapping, "\"mapping\":[0,[1]]"),
                        remap1 + "value 0 of row 0 maps to 40 on setR8" + most + "\n"
                                + remap1 + "a source on setR8 whose row 1 is 16, and a key is 0"
                                + " to 15"),
                new Wrong("ymxs-check", json.replace(half, transformation("one", "40"))
                        .replace(values, "\"values\":[0,13]"),
                        at0 + "a source on setR8 whose row 1 is 13, and a key is 0 to 0\n"
                                + at0 + "value 0 of row 0 maps to 40 on setR8" + most),
                new Wrong("ymxs-check", json.replace(mapping, "\"mapping\":[[1,1],[1,0]]"),
                        "row 0: Timer A: " + parts),
                new Wrong("ymxs-check", json.replace(values, "\"values\":[100,0]"),
                        at0 + "value 0 of row 0 maps to 50 on setR8" + most + "\n"
                                + remap1 + "value 0 of row 0 maps to 100 on setR8" + most),
                new Wrong("ymxs-check", json.replace(timer, before
                        + "\"mapping\":[[1,1],[1]]}"), "row 0: Timer A: " + parts))) {
            wrongInBothTrees(wrong);
        }

        assertTrue(both("ymxs-check", json.replace(half, transformation("half", halves(255)))
                .getBytes(StandardCharsets.UTF_8)).length > 0,
                "a transformation of 255 entries, each 0 to 255, reads clean");
        String two = json.replace(half, "\"transformations\":[{\"name\":\"half\",\"entries\":["
                + halves(16) + "]},{\"name\":\"half\",\"entries\":[" + halves(256) + "]}],")
                .replace(mapping, "\"mapping\":[[1],[2]]");
        assertTrue(both("ymxs-check", two.getBytes(StandardCharsets.UTF_8)).length > 0,
                "a table of 16 entries and one of 256, both named half, read clean");
        String merged = new String(both("ymxs-merge", two.getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8);
        int first = merged.indexOf("\"name\": \"half\"");
        assertTrue(first >= 0 && merged.indexOf("\"name\": \"half\"", first + 1) > first,
                "a table of 16 entries and one of 256 named half are two transformations: "
                        + merged);
    }

    /** A tune of version 7 in JSON: sources {@code a} and {@code b}, each
     *  of one row of 16, started on R8 at rows 0 and 1, a remap at row 2
     *  through {@code half} of 16 entries, and {@code a} started again at
     *  row 3. */
    private static final String EQUAL_ROWS = """
            {"format":"ymxs","version":7,"tunes":[{"title":"","composer":"",
            "writer":"t","rate":50,"rows":4,"repeat":0,
            "sources":[{"name":"a","repeat":0,"values":[16]},
            {"name":"b","repeat":0,"values":[16]}],
            "transformations":[{"name":"half","entries":[HALVES]}],
            "timerA":{"shape":[0,0,3,0],"target":[8,8,-1,8],"source":[1,2,-1,1],
            "prescaler":[50,50,-1,50],"count":[60,60,-1,60],"timerReset":[1,1,-1,1],
            "placeReset":[1,1,-1,1],"deferred":[0,0,-1,0],"mapping":[0,0,[1],0]}}]}
            """.replace("HALVES", halves(16));

    /**
     * The prefixes of SPEC.md 1.12, and the entries a check reads, are the
     * same in both trees. A line of a transformation is prefixed with its
     * number of SPEC.md 1.9 and its name, in that number order, where the
     * file lists the transformations in the other order. A line of the
     * values of a remap is prefixed with the row of the start it is read
     * against, one line for each source of equal rows under two names, at
     * the first start that connects each. A value through a table of 16
     * entries with entry 1 of 300 is read against the last key and through
     * entry 0, at the start and at the remap.
     */
    @Test
    void thePrefixesAndTheEntriesOfSpec112AreTheSameInBothTrees() throws Exception {
        String json = SEVEN_JSON;
        String half = transformation("half", halves(256));
        String values = "\"values\":[13,0]";
        String mapping = "\"mapping\":[[1],0]";
        for (String each : List.of(half, values, mapping)) {
            assertTrue(json.contains(each), "the tune has " + each);
        }
        String listed = json.replace(values, "\"values\":[1,2]")
                .replace(mapping, "\"mapping\":[[2],[1]]");
        StringBuilder spoilt = new StringBuilder("40,300");
        for (int key = 2; key < 16; key++) {
            spoilt.append(',').append(key - 2);
        }
        String most = ", and the target is 0 to 31";
        String key15 = "a source on setR8 whose row 2 is 20, and a key is 0 to 15";
        String forty = "value 0 of row 0 maps to 40 on setR8" + most;
        String at0 = "tune 1: row 0: Timer A: ";
        String remap = "tune 1: row 1: Timer A: start of row 0: ";
        String equal = "a source on setR8 whose row 0 is 16, and a key is 0 to 15";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", listed.replace(half, "\"transformations\":["
                        + "{\"name\":\"bad\",\"entries\":[1,2,300]},"
                        + "{\"name\":\"good\",\"entries\":[1,2,3]}],"),
                        "tune 1: transformation 2, bad: entry 2 is 300, and an entry is 0 to"
                                + " 255"),
                new Wrong("ymxs-check", listed.replace(half, "\"transformations\":["
                        + "{\"name\":\"first\",\"entries\":[1,2,300]},"
                        + "{\"name\":\"second\",\"entries\":[1,2,3,400]}],"),
                        "tune 1: transformation 1, second: entry 3 is 400, and an entry is 0"
                                + " to 255\n"
                                + "tune 1: transformation 2, first: entry 2 is 300, and an"
                                + " entry is 0 to 255"),
                new Wrong("ymxs-check", EQUAL_ROWS,
                        "tune 1: row 2: Timer A: start of row 0: " + equal + "\n"
                                + "tune 1: row 2: Timer A: start of row 1: " + equal),
                new Wrong("ymxs-check", json.replace(half, transformation("v", spoilt.toString()))
                        .replace(values, "\"values\":[0,1,20]")
                        .replace(mapping, "\"mapping\":[[1],[1]]"),
                        "tune 1: transformation 1, v: entry 1 is 300, and an entry is 0 to 255\n"
                                + at0 + key15 + "\n" + at0 + forty + "\n"
                                + remap + forty + "\n" + remap + key15))) {
            wrongInBothTrees(wrong);
        }
    }

    /** A tune of version 7 in JSON with errors in remaps on Timers A, B
     *  and D: several targets and connections on each timer, a connection
     *  started at two rows, a remap before a later start, and equal
     *  mappings at several rows. {@code big} has 256 entries, entry k k. */
    private static final String REMAPPED = """
            {"format":"ymxs","version":7,"tunes":[{"title":"","composer":"",
            "writer":"remap errors","rate":50,"rows":12,"repeat":0,
            "sources":[{"name":"lo","repeat":0,"values":[3,20]},
            {"name":"hi","repeat":0,"values":[40,5]},
            {"name":"tone","repeat":0,"values":[[300,16],[10,2]]},
            {"name":"note","repeat":0,"values":[[1,1,12],[1,1,20]]},
            {"name":"env","repeat":0,"values":[[255,0]]}],
            "transformations":[{"name":"up","entries":[20,21,22,23,24,25,26,27,28,29,30,31,
            32,33,34,35]},{"name":"V15","entries":[0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]},
            {"name":"big","entries":[KEYS]}],
            "timerA":{"shape":[0,3,0,3,-1,3,3,-1,3,-1,-1,-1],
            "target":[8,-1,14,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "source":[1,-1,3,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "prescaler":[50,-1,50,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "count":[60,-1,60,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "timerReset":[1,-1,1,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "placeReset":[1,-1,1,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "deferred":[0,-1,0,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "mapping":[0,[1],0,[1],-1,[1],[0,2],-1,[1],-1,-1,-1]},
            "timerB":{"shape":[0,-1,-1,-1,3,-1,-1,0,3,3,-1,3],
            "target":[18,-1,-1,-1,-1,-1,-1,8,-1,-1,-1,-1],
            "source":[4,-1,-1,-1,-1,-1,-1,2,-1,-1,-1,-1],
            "prescaler":[50,-1,-1,-1,-1,-1,-1,50,-1,-1,-1,-1],
            "count":[60,-1,-1,-1,-1,-1,-1,60,-1,-1,-1,-1],
            "timerReset":[1,-1,-1,-1,-1,-1,-1,1,-1,-1,-1,-1],
            "placeReset":[1,-1,-1,-1,-1,-1,-1,1,-1,-1,-1,-1],
            "deferred":[0,-1,-1,-1,-1,-1,-1,0,-1,-1,-1,-1],
            "mapping":[0,-1,-1,-1,[0,0,2],-1,-1,0,[3],[0,0,2],-1,[3]]},
            "timerD":{"shape":[0,0,3,3,0,3,0,3,-1,-1,3,-1],
            "target":[10,8,-1,-1,10,-1,20,-1,-1,-1,-1,-1],
            "source":[1,1,-1,-1,1,-1,5,-1,-1,-1,-1,-1],
            "prescaler":[50,50,-1,-1,50,-1,50,-1,-1,-1,-1,-1],
            "count":[60,60,-1,-1,60,-1,60,-1,-1,-1,-1,-1],
            "timerReset":[1,1,-1,-1,1,-1,1,-1,-1,-1,-1,-1],
            "placeReset":[1,1,-1,-1,1,-1,1,-1,-1,-1,-1,-1],
            "deferred":[0,0,-1,-1,0,-1,0,-1,-1,-1,-1,-1],
            "mapping":[0,0,0,[1],0,[2],0,[1],-1,-1,[2],-1]}}]}
            """.replace("KEYS", String.join(",", java.util.stream.IntStream.range(0, 256)
            .mapToObj(String::valueOf).toList()));

    /**
     * A remap of a file of version 7 is read against every start on its
     * timer at any row, part i for register i of the target of each, and
     * the first of another number of parts than such a target reads is the
     * one line of json.md 8.1 in both trees: the remap of row 1 on Timer A,
     * of one part, against the start of setToneA of row 2.
     */
    @Test
    void aRemapOfAnotherNumberOfPartsIsOneLineInBothTrees() throws Exception {
        wrongInBothTrees("ymxs-check", REMAPPED.getBytes(StandardCharsets.UTF_8), 1,
                "row 1: Timer A: a mapping of 1 parts on setToneA, which reads 2");
    }

    /** {@link #REMAPPED} at version 13, a change of the mapping a part a
     *  register: the part of R8 through {@code up} on Timer A, of R1 through
     *  {@code V15} at row 6, of R9 through {@code V15} and of R8 through
     *  {@code big} on Timer B, and of R10 and R8 through {@code up} and
     *  {@code V15} on Timer D, each start setting the identity for every
     *  register of its target. */
    private static final String REMAPPED13 = """
            {"format":"ymxs","version":13,"tunes":[{"title":"","composer":"",
            "writer":"remap errors","rate":50,"rows":12,"repeat":0,
            "sources":[{"name":"lo","repeat":0,"values":[3,20]},
            {"name":"hi","repeat":0,"values":[40,5]},
            {"name":"tone","repeat":0,"values":[[300,16],[10,2]]},
            {"name":"note","repeat":0,"values":[[1,1,12],[1,1,20]]},
            {"name":"env","repeat":0,"values":[[255,0]]}],
            "transformations":[{"name":"up","entries":[20,21,22,23,24,25,26,27,28,29,30,31,
            32,33,34,35]},{"name":"V15","entries":[0,1,2,3,4,5,6,7,8,9,10,11,12,13,14,15]},
            {"name":"big","entries":[KEYS]}],
            "timerA":{"source":[1,-1,3,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "target":[8,-1,14,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "prescaler":[50,-1,50,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "count":[60,-1,60,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "timerReset":[1,-1,1,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "placeReset":[1,-1,1,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "mapping":{"r0":[-1,-1,0,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "r1":[-1,-1,0,-1,-1,-1,2,-1,-1,-1,-1,-1],
            "r8":[0,1,-1,1,-1,1,-1,-1,1,-1,-1,-1]}},
            "timerB":{"source":[4,-1,-1,-1,-1,-1,-1,2,-1,-1,-1,-1],
            "target":[18,-1,-1,-1,-1,-1,-1,8,-1,-1,-1,-1],
            "prescaler":[50,-1,-1,-1,-1,-1,-1,50,-1,-1,-1,-1],
            "count":[60,-1,-1,-1,-1,-1,-1,60,-1,-1,-1,-1],
            "timerReset":[1,-1,-1,-1,-1,-1,-1,1,-1,-1,-1,-1],
            "placeReset":[1,-1,-1,-1,-1,-1,-1,1,-1,-1,-1,-1],
            "mapping":{"r2":[0,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "r3":[0,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1],
            "r8":[-1,-1,-1,-1,-1,-1,-1,0,3,-1,-1,3],
            "r9":[0,-1,-1,-1,2,-1,-1,-1,-1,2,-1,-1]}},
            "timerD":{"source":[1,1,-1,-1,1,-1,5,-1,-1,-1,-1,-1],
            "target":[10,8,-1,-1,10,-1,20,-1,-1,-1,-1,-1],
            "prescaler":[50,50,-1,-1,50,-1,50,-1,-1,-1,-1,-1],
            "count":[60,60,-1,-1,60,-1,60,-1,-1,-1,-1,-1],
            "timerReset":[1,1,-1,-1,1,-1,1,-1,-1,-1,-1,-1],
            "placeReset":[1,1,-1,-1,1,-1,1,-1,-1,-1,-1,-1],
            "mapping":{"r8":[-1,0,0,1,-1,2,-1,1,-1,-1,2,-1],
            "r10":[0,-1,0,1,0,2,-1,1,-1,-1,2,-1],
            "r11":[-1,-1,-1,-1,-1,-1,0,-1,-1,-1,-1,-1],
            "r12":[-1,-1,-1,-1,-1,-1,0,-1,-1,-1,-1,-1]}}}]}
            """.replace("KEYS", String.join(",", java.util.stream.IntStream.range(0, 256)
            .mapToObj(String::valueOf).toList()));

    /**
     * A change of the mapping is read against every start on its timer at
     * any row, in both trees alike: each source on its target through its
     * parts once, under the row of its first start, in source-row and value
     * order, a register the change lists through its part and every other
     * through the part the timer keeps at that start (SPEC.md 1.12). Timer
     * A has two starts, B two and D four, on five targets. CheckTest reads
     * the same tune built as a structure.
     */
    @Test
    void changesOfTheMappingOnThreeTimersReadTheSameInBothTrees() throws Exception {
        String twenty = " whose row 1 is 20, and a key is 0 to 15";
        List<String> a = List.of("Timer A: start of row 0: a source on setR8" + twenty,
                "Timer A: start of row 2: value 0 of row 0 maps to 300 on setToneA, and the"
                        + " target is 0 to 255",
                "Timer A: start of row 2: value 1 of row 0 maps to 16 on setToneA, and the"
                        + " target is 0 to 15");
        List<String> d = List.of("Timer D: start of row 0: a source on setR10" + twenty,
                "Timer D: start of row 1: a source on setR8" + twenty);
        String b0 = "Timer B: start of row 0: a source on setVoiceB" + twenty;
        String b7 = "Timer B: start of row 7: value 0 of row 0 maps to 40 on setR8, and the"
                + " target is 0 to 31";
        List<String> lines = new ArrayList<>();
        a.forEach(line -> lines.add("row 1: " + line));
        lines.add("row 2: Timer A: a source on setToneA whose row 0 is 300, and the target is"
                + " 0 to 255");
        lines.add("row 2: Timer A: a source on setToneA whose row 0 is 16, and the target is 0"
                + " to 15");
        a.forEach(line -> lines.add("row 3: " + line));
        d.forEach(line -> lines.add("row 3: " + line));
        lines.add("row 4: " + b0);
        lines.add("row 4: " + b7);
        a.forEach(line -> lines.add("row 5: " + line));
        d.forEach(line -> lines.add("row 5: " + line));
        lines.add("row 6: Timer A: start of row 2: value 0 of row 0 maps to 300 on setToneA,"
                + " and the target is 0 to 255");
        lines.add("row 6: Timer A: start of row 2: a source on setToneA whose row 0 is 16,"
                + " and a key is 0 to 15");
        lines.add("row 7: Timer B: a source on setR8 whose row 0 is 40, and the target is 0"
                + " to 31");
        d.forEach(line -> lines.add("row 7: " + line));
        a.forEach(line -> lines.add("row 8: " + line));
        lines.add("row 8: " + b7);
        lines.add("row 9: " + b0);
        lines.add("row 9: " + b7);
        d.forEach(line -> lines.add("row 10: " + line));
        lines.add("row 11: " + b7);
        wrongInBothTrees("ymxs-check", REMAPPED13.getBytes(StandardCharsets.UTF_8), 1,
                String.join("\n", lines.stream().map(line -> "tune 1: " + line).toList()));
    }

    /**
     * A name in a reported line is one line in both trees, each line feed
     * in it written as the two characters {@code \n} and each carriage
     * return as {@code \r} (SPEC.md 1.12; json.md 8.1, csv.md 5.1). In JSON,
     * for each of the two: a transformation with an entry of 300, through
     * ymxs-check and through ymxs-json-to-csv, which reports the structure
     * before the line of tools.md 7.4; a transformation with an entry of
     * {@code 1e1}; a source with a value of {@code "x"}; and an unstarted
     * source and an unused transformation. In CSV, where a line feed ends
     * the line (csv.md 2.6), a carriage return: a transformation with an
     * entry of 300, an unstarted source and an unused transformation, and a
     * source of a row of several values in a file of version 3.
     */
    @Test
    void aNameInAReportedLineIsOneLineInBothTrees() throws Exception {
        String json = SEVEN_JSON;
        String name = "\"name\":\"half\"";
        String tone = "\"name\":\"a tone\"";
        String entries = "\"entries\":[0,0,1,";
        String values = "\"values\":[13,0]";
        String sources = "\"sources\":[{\"name\":\"a tone\",\"repeat\":0,\"values\":[13,0]}";
        String half = transformation("half", halves(256));
        for (String each : List.of(name, tone, entries, values, sources, half)) {
            assertTrue(json.contains(each), "the tune has " + each);
        }
        String csv = new String(both("ymxs-json-to-csv", json.getBytes(
                StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        String opens = "### transformation\nname\nhalf\n";
        String keys = "### entry\nkey,entry\n0,0\n1,0\n2,1\n";
        String registers = "\n### registers\n";
        for (String each : List.of(opens, keys, registers)) {
            assertTrue(csv.contains(each), "the tune has " + each);
        }
        assertTrue(THREE_CSV.contains("a tone,0\n"), "the tune of version 3 has a tone");
        String high = ": entry 2 is 300, and an entry is 0 to 255";
        String started = ", is started by no row, and a source a tune does not run is"
                + " dropped where this form is read";
        String used = ", is used by no row, and a transformation a tune does not map"
                + " through is dropped where this form is read";
        String whole = ", and this form requires a whole number";
        List<Wrong> wrong = new ArrayList<>();
        for (String escape : List.of("\\n", "\\r")) {
            // the JSON escape of each character is its form in the line
            String ha = "ha" + escape + "lf";
            String idle = "id" + escape + "le";
            String other = "ot" + escape + "her";
            String at = "a" + escape + "tone";
            String named = json.replace(name, "\"name\":\"" + ha + "\"");
            String spoilt = named.replace(entries, "\"entries\":[0,0,300,");
            wrong.add(new Wrong("ymxs-check", spoilt, "tune 1: transformation 1, " + ha + high));
            wrong.add(new Wrong("ymxs-json-to-csv", spoilt,
                    "tune 1: transformation 1, " + ha + high));
            wrong.add(new Wrong("ymxs-check", named.replace(entries, "\"entries\":[0,1e1,1,"),
                    ha + " at entry 1 is 1e1" + whole));
            wrong.add(new Wrong("ymxs-check", json.replace(tone, "\"name\":\"" + at + "\"")
                    .replace(values, "\"values\":[13,\"x\"]"), at + " at row 1 is \"x\"" + whole));
            wrong.add(new Wrong("ymxs-check", json.replace(sources, sources
                    + ",{\"name\":\"" + idle + "\",\"values\":[1]}").replace(half,
                    half.replace("]}],", "]},{\"name\":\"" + other + "\",\"entries\":[0]}],")),
                    "source 2, " + idle + started + "\ntransformation 2, " + other + used));
        }
        wrong.add(new Wrong("ymxs-csv-to-json", csv.replace(opens,
                "### transformation\nname\nha\rlf\n").replace(keys,
                "### entry\nkey,entry\n0,0\n1,0\n2,300\n"),
                "tune 1: transformation 1, ha\\rlf" + high));
        wrong.add(new Wrong("ymxs-csv-to-json", tables(csv, SHAPES).replace(registers,
                "\n### source\nname,repeat\nid\rle,0\n\n### value\nrow,value\n0,1\n\n"
                        + "### transformation\nname\not\rher\n\n### entry\nkey,entry\n0,0\n"
                        + registers),
                "source 2, id\\rle" + started + "\ntransformation 2, ot\\rher" + used));
        wrong.add(new Wrong("ymxs-csv-to-json", THREE_CSV.replace("a tone,0\n", "a\rtone,0\n")
                .replace("row,value\n0,13\n1,0", "row,value1,value2\n0,13,1\n1,0,1"),
                "source a\\rtone has a row of several values, and version 3 has one value a"
                        + " row"));
        for (Wrong one : wrong) {
            wrongInBothTrees(one);
        }
    }

    /**
     * A start whose source has other values a row than its target reads is
     * the one line of json.md 8.1 and csv.md 5.1 in both trees, read after
     * the columns of the start, so the line of a register the same row sets
     * above its most is left unreported (SPEC.md 3.2.1): a source of one
     * value a row on {@code setNoiseB}, and of two on {@code setR8}, in
     * each form. The register alone is its line of SPEC.md 1.11. Where a
     * column of that start read after its target is an error of the form,
     * the line of that column is the one line (json.md 7.1 step 8, csv.md
     * 4.1 step 6): a mapping through transformation 2 of a tune of one
     * transformation on {@code setNoiseB}, and a count of {@code "x"} on
     * {@code setR8}, in each form. A source of no rows on {@code setNoiseB}
     * is the line of a source of 1 values a row (json.md 4.2, csv.md 3.6):
     * in JSON an empty {@code values}, and in CSV a source with no {@code
     * value} block and one whose {@code value} block has no row line.
     */
    @Test
    void aSourceOfOtherValuesARowThanItsTargetReadsIsOneLineInBothTrees() throws Exception {
        String json = SEVEN_JSON;
        String target = "\"target\":[8,-1]";
        String values = "\"values\":[13,0]";
        String count = "\"count\":[60,-1]";
        String mapping = "\"mapping\":[[1],0]";
        String timer = "\"timerA\":";
        for (String each : List.of(target, values, count, mapping, timer)) {
            assertTrue(json.contains(each), "the tune has " + each);
        }
        String csv = tables(new String(both("ymxs-json-to-csv", json.getBytes(
                StandardCharsets.UTF_8)), StandardCharsets.UTF_8), SHAPES);
        String start = "0,0,8,1,50,60,1,1,0,1,0,1\n";
        String rows = "row,value\n0,13\n1,0\n";
        String block = "### value\n" + rows + "\n";
        String registers = "### registers\nrow,r0,r1,r2,r3,r4,r5,r6,r7,r8,r9,r10,r11,r12,r13\n";
        for (String each : List.of(start, block, registers)) {
            assertTrue(csv.contains(each), "the tune has " + each);
        }
        String r9 = json.replace(timer, "\"registers\":{\"r9\":[40,-1]},\n" + timer);
        String r8 = json.replace(timer, "\"registers\":{\"r8\":[40,-1]},\n" + timer);
        String one = "a source of 1 values a row on setNoiseB, which reads 2";
        String two = "a source of 2 values a row on setR8, which reads 1";
        String maps = "row 0 maps through transformation 2, and the tune has 1";
        String pairs = "row,value1,value2\n0,13,1\n1,0,1\n";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", r9, "tune 1: row 0: R9 is 0 to 31, and this row sets it"
                        + " to 40"),
                new Wrong("ymxs-check", r9.replace(target, "\"target\":[23,-1]"), one),
                new Wrong("ymxs-check", r8.replace(values, "\"values\":[[13,1],[0,1]]"), two),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,0,23,1,50,60,1,1,0,1,0,1\n")
                        .replace(registers, registers + "0,,,,,,,,,,40,,,,\n"), one),
                new Wrong("ymxs-csv-to-json", csv.replace(rows, pairs)
                        .replace(registers, registers + "0,,,,,,,,,40,,,,,\n"), two),
                new Wrong("ymxs-check", json.replace(target, "\"target\":[23,-1]")
                        .replace(mapping, "\"mapping\":[[2],0]"), maps),
                new Wrong("ymxs-check", json.replace(values, "\"values\":[[13,1],[0,1]]")
                        .replace(count, "\"count\":[\"x\",-1]"),
                        "Timer A's count at row 0 is \"x\", and this form requires a whole"
                                + " number"),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,0,23,1,50,60,1,1,0,2,0,1\n"),
                        maps),
                new Wrong("ymxs-csv-to-json", csv.replace(rows, pairs)
                        .replace(start, "0,0,8,1,50,x,1,1,0,1,0,1\n"),
                        "count is \"x\", and this form requires a whole number"),
                new Wrong("ymxs-check", json.replace(values, "\"values\":[]")
                        .replace(target, "\"target\":[23,-1]"), one),
                new Wrong("ymxs-csv-to-json", csv.replace(block, "")
                        .replace(start, "0,0,23,1,50,60,1,1,0,1,0,1\n"), one),
                new Wrong("ymxs-csv-to-json", csv.replace(rows, "row,value\n")
                        .replace(start, "0,0,23,1,50,60,1,1,0,1,0,1\n"), one))) {
            wrongInBothTrees(wrong);
        }
    }

    /**
     * Each condition of csv.md 5.1 that version 7 adds is one line in both
     * trees. White space is the Unicode property White_Space, so U+00A0
     * splits a {@code mapping} cell and ends a whole number, and a whole
     * number is of the digits 0 to 9 (csv.md 1.3, 1.7). A reader reads a
     * transformation of any number of entries, an absent {@code entry}
     * block for 0, and a count outside 1 to 256 is a line of the structure
     * (csv.md 3.12; SPEC.md 1.11), as is a value of 16 through a table of
     * 16 entries.
     */
    @Test
    void eachErrorOfTheCsvFormOfVersion7IsOneLineInBothTrees() throws Exception {
        String csv = tables(new String(both("ymxs-json-to-csv", SEVEN_JSON.getBytes(
                StandardCharsets.UTF_8)), StandardCharsets.UTF_8), SHAPES);
        String opens = "### transformation\nname\nhalf\n";
        String keys = "### entry\nkey,entry\n0,0\n1,0\n";
        String values = "row,value\n0,13\n1,0\n";
        String columns = ",placeReset,deferred,mapping,first,last\n";
        String start = "0,0,8,1,50,60,1,1,0,1,0,1\n";
        String remap = "1,3,,,,,,,,0,,\n";
        for (String each : List.of(opens, keys, values, columns, start, remap)) {
            assertTrue(csv.contains(each), "the tune has " + each);
        }
        assertTrue(both("ymxs-csv-to-json", csv.replace(values,
                "row,value\n0,13\u00a0\n1,0\n").getBytes(StandardCharsets.UTF_8)).length > 0,
                "a value followed by U+00A0 reads");
        StringBuilder block = new StringBuilder("### entry\nkey,entry\n");
        StringBuilder first = new StringBuilder("### entry\nkey,entry\n");
        for (int key = 0; key < 256; key++) {
            block.append(key).append(',').append(key / 2).append('\n');
            if (key < 16) {
                first.append(key).append(',').append(key / 2).append('\n');
            }
        }
        assertTrue(csv.contains(block + "\n"), "the tune has the 256 entries of half");
        String sixteen = csv.replace(block, first);
        assertTrue(both("ymxs-csv-to-json", sixteen.getBytes(StandardCharsets.UTF_8))
                .length > 0, "a transformation of 16 entries reads");
        String part = ", and this form requires a whole number a part";
        String counted = "tune 1: transformation 1, half: the transformation has ";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-csv-to-json", csv.replace(block + "\n", ""),
                        counted + "0 entries, and a transformation has 1 to 256"),
                new Wrong("ymxs-csv-to-json", csv.replace(block, block + "256,128\n"),
                        counted + "257 entries, and a transformation has 1 to 256"),
                new Wrong("ymxs-csv-to-json", sixteen.replace(values, "row,value\n0,16\n1,0\n"),
                        "tune 1: row 0: Timer A: a source on setR8 whose row 0 is 16, and a key"
                                + " is 0 to 15"),
                new Wrong("ymxs-csv-to-json",
                        csv.replace("ymxs," + SHAPES + ",1", "ymxs,16,1"),
                        "version 16, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14 or 15"),
                new Wrong("ymxs-csv-to-json", csv.replace(opens, opens + "other\n"),
                        "tune 1 opens a transformation with 2 rows, and one row opens it"),
                new Wrong("ymxs-csv-to-json", csv.replace(opens, ""),
                        "tune 1 opens entries before any transformation"),
                new Wrong("ymxs-csv-to-json", csv.replace(keys,
                        "### entry\nkey,entry\n0,0\n1,x\n"),
                        "entry is \"x\", and this form requires a whole number"),
                new Wrong("ymxs-csv-to-json", csv.replace(remap, "1,5,,,,,,,,0,,\n"),
                        "row 1 sets shape 5 of an effect, and a shape is 0, 1, 2, 3 or 4"),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,0,8,1,50,60,1,1,0,1 x,0,1\n"),
                        "mapping is \"1 x\"" + part),
                new Wrong("ymxs-csv-to-json", csv.replace(start,
                        "0,0,8,1,50,60,1,1,0,\u0661,0,1\n"), "mapping is \"\u0661\"" + part),
                new Wrong("ymxs-csv-to-json", csv.replace(columns,
                        ",placeReset,deferred,first,last\n"),
                        "mapping is \"\"" + part),
                new Wrong("ymxs-csv-to-json", csv.replace(remap, "1,3,,,,,,,,0 0,,\n"),
                        "mapping is \"0 0\", and a mapping of the identity in every part is 0"),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,0,8,1,50,60,1,1,0,2,0,1\n"),
                        "row 0 maps through transformation 2, and the tune has 1"),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,0,8,1,50,60,1,1,0,0,0,1\n"),
                        "transformation 1, half, is used by no row, and a transformation a"
                                + " tune does not map through is dropped where this form is"
                                + " read"),
                new Wrong("ymxs-csv-to-json", csv.replace(start,
                        "0,0,8,1,50,60,1,1,0,1\u00a01,0,1\n"),
                        "row 0: Timer A: a mapping of 2 parts on setR8, which reads 1"),
                new Wrong("ymxs-csv-to-json", csv.replace(values,
                        "row,value\n0,\u0661\u0663\n1,0\n"),
                        "value is \"\u0661\u0663\", and this form requires a whole number"))) {
            wrongInBothTrees(wrong);
        }
    }

    /**
     * In a CSV file of version 6 or before, a reader skips the
     * {@code mapping} column and reads a {@code transformation} or an
     * {@code entry} block as a block of any other name (csv.md 3.10, 4.1
     * step 5): the first such block in file order is the line of the tools
     * of 0.6.0, read before the cells of the block and before the timer
     * blocks. Without the two blocks, a remap there is a shape outside 0
     * to 2.
     */
    @Test
    void aTransformationOrAnEntryBlockOfVersion6IsOneLineInBothTrees() throws Exception {
        String csv = tables(new String(both("ymxs-json-to-csv", SEVEN_JSON.getBytes(
                StandardCharsets.UTF_8)), StandardCharsets.UTF_8), SHAPES);
        String opens = "### transformation\nname\nhalf\n\n";
        String keys = "### entry\nkey,entry\n0,0\n1,0\n";
        String start = "0,0,8,1,50,60,1,1,0,1,0,1\n";
        String remap = "1,3,,,,,,,,0,,\n";
        for (String each : List.of(opens + keys, start, remap, "\n### registers\n")) {
            assertTrue(csv.contains(each), "the tune has " + each);
        }
        String entries = csv.substring(csv.indexOf(keys), csv.indexOf("### registers\n"));
        String six = csv.replace("ymxs," + SHAPES + ",1", "ymxs,6,1");
        String bare = six.replace(opens, "").replace(entries, "");
        assertTrue(both("ymxs-csv-to-json", bare.replace(remap, "")
                .replace(start, "0,0,8,1,50,60,1,1,0,x,0,1\n").getBytes(StandardCharsets.UTF_8))
                .length > 0, "a reader skips the mapping column of a file of version 6");
        String transformation = "tune 1 opens a \"### transformation\" table, which this form"
                + " does not have";
        String entry = "tune 1 opens a \"### entry\" table, which this form does not have";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-csv-to-json", six, transformation),
                new Wrong("ymxs-csv-to-json", six.replace(entries, ""), transformation),
                new Wrong("ymxs-csv-to-json", six.replace(opens, ""), entry),
                new Wrong("ymxs-csv-to-json", six.replace(opens, "")
                        .replace(keys, "### entry\nkey,entry\n0,x\n1,0\n"), entry),
                new Wrong("ymxs-csv-to-json", six.replace(opens + entries, entries + opens),
                        entry),
                new Wrong("ymxs-csv-to-json", csv.replace("ymxs," + SHAPES + ",1", "ymxs,4,1"),
                        transformation),
                new Wrong("ymxs-csv-to-json", bare,
                        "row 1 sets shape 3 of an effect, and a shape is 0, 1 or 2"))) {
            wrongInBothTrees(wrong);
        }
    }

    /**
     * A source value that is not a whole number is one error of the form,
     * the same line in both trees: in JSON for a value and for an element of
     * a row of two (json.md 8.1), in CSV for a {@code value} cell that is a
     * text, empty, or outside 32 bits (csv.md 1.7, 5.2).
     */
    @Test
    void aSourceValueThatIsNotAWholeNumberIsOneLineInBothTrees() throws Exception {
        String json = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        String csv = new String(file("doc/tunes/example.csv"), StandardCharsets.UTF_8);
        String values = "\"values\": [13,0]";
        String cells = "row,value\n0,13\n1,0\n";
        assertTrue(json.contains(values) && csv.contains(cells),
                "the example has one source of 13 and 0");
        String whole = ", and this form requires a whole number";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", json.replace(values, "\"values\": [13, \"x\"]"),
                        "square 13 at row 1 is \"x\"" + whole),
                new Wrong("ymxs-check", json.replace(values, "\"values\": [13, 1.5]"),
                        "square 13 at row 1 is 1.5" + whole),
                new Wrong("ymxs-check", json.replace(values,
                        "\"values\": [[13, \"x\"], [0, 1]]"),
                        "square 13 at row 0 is \"x\"" + whole),
                new Wrong("ymxs-csv-to-json", csv.replace(cells, "row,value\n0,x\n1,0\n"),
                        "value is \"x\"" + whole),
                new Wrong("ymxs-csv-to-json", csv.replace(cells, "row,value\n0,\n1,0\n"),
                        "value1 is \"\"" + whole),
                new Wrong("ymxs-csv-to-json", csv.replace(cells,
                        "row,value\n0,2147483648\n1,0\n"),
                        "value is \"2147483648\"" + whole))) {
            wrongInBothTrees(wrong);
        }
    }

    /** The last version of a timer of a {@code shape} column (json.md
     *  2.4). */
    private static final int SHAPES = 12;

    /** The columns of a timer in a file of version 3 to 12, in the order an
     *  emitter of version 12 emits them. */
    private static final List<String> SHAPED = List.of("shape", "target", "source",
            "prescaler", "count", "timerReset", "placeReset", "deferred", "mapping", "first",
            "last");

    /**
     * The cells of one row of a timer of version 13, {@code cells} by
     * column name, as the cells of {@link #SHAPED}: shape 2 where the row
     * stops, 0 where it sets a source, 1 where it sets a prescaler or a
     * count, 3 where it sets a mapping and 4 where it sets a cut, each cell
     * the shape selects as it is but a reset or a deferral, 1 or 0, and
     * {@code none} in every other cell. A row that leaves the timer is
     * {@code none} in every cell. A tune of version 12 written again at
     * version 13 has a change of one of these alone at a row.
     */
    private static List<String> shaped(Map<String, String> cells, String none) {
        java.util.function.Predicate<String> has =
                column -> !cells.getOrDefault(column, none).equals(none);
        String shape;
        List<String> selected;
        if (has.test("stop")) {
            shape = "2";
            selected = List.of();
        } else if (has.test("source")) {
            shape = "0";
            selected = SHAPED.subList(1, SHAPED.size());
        } else if (has.test("prescaler") || has.test("count")) {
            shape = "1";
            selected = List.of("prescaler", "count", "timerReset", "placeReset");
        } else if (has.test("mapping")) {
            shape = "3";
            selected = List.of("mapping");
        } else if (has.test("first")) {
            shape = "4";
            selected = List.of("first", "last");
        } else {
            shape = none;
            selected = List.of();
        }
        List<String> out = new ArrayList<>(List.of(shape));
        for (String column : SHAPED.subList(1, SHAPED.size())) {
            boolean flag = List.of("timerReset", "placeReset", "deferred").contains(column);
            out.add(!selected.contains(column) ? none
                    : flag ? (has.test(column) ? "1" : "0")
                    : cells.getOrDefault(column, none));
        }
        return out;
    }

    /** Whether a file of {@code version} has the column {@code named} of
     *  {@link #SHAPED}, {@code leave} the columns a fixture leaves out
     *  (json.md 2.4). */
    private static boolean has(String named, int version, String... leave) {
        return !List.of(leave).contains(named)
                && (version >= 8 || !named.equals("first") && !named.equals("last"))
                && (version >= 7 || !named.equals("mapping"))
                && (version >= 5 || !named.equals("deferred"));
    }

    /** {@code json}, a file of this version, with each column of runs
     *  written as its cells (json.md 1.9). */
    private static String cells(String json) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode tree = (ObjectNode) mapper.readTree(json);
        expand(tree);
        return mapper.writeValueAsString(tree);
    }

    /** {@code tree}, a file of this version, with each column of runs
     *  written as its cells (json.md 1.9). */
    private static void expand(ObjectNode tree) {
        for (JsonNode tune : tree.get("tunes")) {
            for (String key : List.of("registers", "syncSteps", "timerA", "timerB", "timerC",
                    "timerD")) {
                if (tune.get(key) instanceof ObjectNode columns) {
                    columns(columns);
                }
            }
        }
    }

    /** {@code json}, a file of this version, as a file of {@code version}
     *  of the shape layout, without the columns {@code leave}: each column of
     *  runs read into its cells (json.md 1.9). */
    private static String shaped(String json, int version, String... leave) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode tree = (ObjectNode) mapper.readTree(json);
        tree.put("version", version);
        expand(tree);
        for (JsonNode tune : tree.get("tunes")) {
            int rows = tune.get("rows").intValue();
            for (String timer : List.of("timerA", "timerB", "timerC", "timerD")) {
                JsonNode columns = tune.get(timer);
                if (columns == null) {
                    continue;
                }
                List<ArrayNode> arrays = new ArrayList<>();
                for (int at = 0; at < SHAPED.size(); at++) {
                    arrays.add(mapper.createArrayNode());
                }
                int first = -1;
                for (int row = 0; row < rows && columns.get("target") != null; row++) {
                    if (first < 0 && columns.get("target").get(row).intValue() >= 0) {
                        first = columns.get("target").get(row).intValue();
                    }
                }
                for (int row = 0; row < rows; row++) {
                    Map<String, String> cells = new LinkedHashMap<>();
                    for (var one : columns.properties()) {
                        if (one.getKey().equals("mapping")) {
                            int target = columns.get("target") != null
                                    && columns.get("target").get(row).intValue() >= 0
                                    ? columns.get("target").get(row).intValue() : first;
                            Map<String, Integer> parts = new LinkedHashMap<>();
                            for (var part : one.getValue().properties()) {
                                int number = part.getValue().get(row).intValue();
                                if (number >= 0) {
                                    parts.put(part.getKey(), number);
                                }
                            }
                            cells.put("mapping", parts.isEmpty() ? "-1"
                                    : mapping(parts(parts, target), ","));
                            continue;
                        }
                        cells.put(one.getKey(), one.getValue().get(row).toString());
                    }
                    List<String> old = shaped(cells, "-1");
                    for (int at = 0; at < SHAPED.size(); at++) {
                        arrays.get(at).add(mapper.readTree(old.get(at)));
                    }
                }
                ObjectNode out = mapper.createObjectNode();
                for (int at = 0; at < SHAPED.size(); at++) {
                    if (has(SHAPED.get(at), version, leave)) {
                        out.set(SHAPED.get(at), arrays.get(at));
                    }
                }
                ((ObjectNode) tune).set(timer, out);
            }
        }
        return mapper.writeValueAsString(tree);
    }

    /** {@code columns}, an object of columns of a file of this version, each
     *  column and each column of an object in it written as its cells: an
     *  element -n below -1 n elements of -1 (json.md 1.9). */
    private static void columns(ObjectNode columns) {
        List<String> keys = new ArrayList<>();
        columns.properties().forEach(one -> keys.add(one.getKey()));
        for (String key : keys) {
            JsonNode column = columns.get(key);
            if (column instanceof ObjectNode inside) {
                columns(inside);
                continue;
            }
            if (!(column instanceof ArrayNode elements)) {
                continue;
            }
            ArrayNode cells = columns.arrayNode();
            for (JsonNode element : elements) {
                int run = element.isInt() && element.intValue() < -1 ? -element.intValue() : 1;
                for (int cell = 0; cell < run; cell++) {
                    cells.add(run > 1 ? columns.numberNode(-1) : element);
                }
            }
            columns.set(key, cells);
        }
    }

    /** The parts of {@code parts}, keyed by register as a form names it,
     *  for the registers of target {@code target} in its order, 0 where a
     *  register is absent. */
    private static List<String> parts(Map<String, Integer> parts, int target) {
        List<String> out = new ArrayList<>();
        for (org.ymxs.YMXS.Register register : org.ymxs.Tunes.registers(
                org.ymxs.Tunes.target(target))) {
            out.add(String.valueOf(parts.getOrDefault(Json.name(register), 0)));
        }
        return out;
    }

    /** A mapping of the shape layout: 0 where every part is 0, and
     *  otherwise the parts, separated by {@code between}, in an array in
     *  JSON. */
    private static String mapping(List<String> parts, String between) {
        if (parts.stream().allMatch(part -> part.equals("0"))) {
            return "0";
        }
        String joined = String.join(between, parts);
        return between.equals(",") ? "[" + joined + "]" : joined;
    }

    /** {@code csv}, tables of this version, as tables of {@code version} of
     *  the shape layout, without the columns {@code leave}. A mapping cell
     *  of pairs is the parts of the target of the start of its row, or of
     *  the first start of its timer, in the order of that target. */
    private static String tables(String csv, int version, String... leave) {
        StringBuilder out = new StringBuilder();
        @Nullable List<String> header = null;
        boolean naming = false;
        int first = -1;
        String[] lines = csv.split("\n", -1);
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            String said = line;
            if (said.startsWith("### ")) {
                naming = said.startsWith("### timer");
                header = null;
            } else if (naming) {
                List<String> columns = List.of(said.split(",", -1));
                first = -1;
                for (int next = index + 1; next < lines.length && !lines[next].isEmpty()
                        && first < 0 && columns.contains("target"); next++) {
                    String cell = lines[next].split(",", -1)[columns.indexOf("target")];
                    first = cell.isEmpty() ? -1 : Integer.parseInt(cell);
                }
                header = List.of(said.split(",", -1));
                naming = false;
                List<String> named = new ArrayList<>(List.of("row"));
                for (String column : SHAPED) {
                    if (has(column, version, leave)) {
                        named.add(column);
                    }
                }
                said = String.join(",", named);
            } else if (header != null && !said.isEmpty()) {
                String[] cells = said.split(",", -1);
                Map<String, String> by = new LinkedHashMap<>();
                for (int at = 0; at < cells.length; at++) {
                    by.put(header.get(at), cells[at]);
                }
                String pairs = by.getOrDefault("mapping", "");
                if (!pairs.isEmpty()) {
                    Map<String, Integer> parts = new LinkedHashMap<>();
                    for (String pair : pairs.split(" ")) {
                        parts.put(pair.substring(0, pair.indexOf(':')),
                                Integer.parseInt(pair.substring(pair.indexOf(':') + 1)));
                    }
                    String target = by.getOrDefault("target", "");
                    by.put("mapping", mapping(parts(parts, target.isEmpty() ? first
                            : Integer.parseInt(target)), " "));
                }
                List<String> old = shaped(by, "");
                List<String> row = new ArrayList<>(List.of(cells[0]));
                for (int at = 0; at < SHAPED.size(); at++) {
                    if (has(SHAPED.get(at), version, leave)) {
                        row.add(old.get(at));
                    }
                }
                said = String.join(",", row);
            } else if (said.startsWith("ymxs," + Json.VERSION + ",")) {
                said = "ymxs," + version + said.substring(("ymxs," + Json.VERSION).length());
            }
            out.append(said).append('\n');
        }
        return out.substring(0, out.length() - 1);
    }

    /** The input of {@code wrong} in both trees: exit 1, and its line. */
    private static void wrongInBothTrees(Wrong wrong) throws Exception {
        wrongInBothTrees(wrong.tool(), wrong.in().getBytes(), 1, wrong.line());
    }

    /** {@code in} through {@code tool} with {@code flags} in both trees:
     *  exit {@code exit}, standard output empty, and {@code line}. */
    private static void wrongInBothTrees(String tool, byte[] in, int exit, String line,
            String... flags) throws Exception {
        Ran java = ran(Path.of("bin"), tool, in, flags);
        Ran go = ran(built(), tool, in, flags);
        assertEquals(exit, java.exit(), tool + " reads " + new String(in,
                StandardCharsets.ISO_8859_1) + ": " + java.said());
        assertEquals(0, java.out().length, tool + " leaves standard output empty");
        assertEquals(tool + ": " + line, java.said().strip(), "the line");
        assertEquals(java.exit(), go.exit(), tool + " exits the same: " + go.said());
        assertArrayEquals(java.out(), go.out(), tool + " writes the same bytes");
        assertEquals(java.said(), go.said(), tool + " reports the same");
    }

    /** A level-0 LHA archive of one stored member, {@code dump}, whose
     *  header declares {@code unpacked} bytes (ym.md 2.5). */
    private static byte[] stored(byte[] dump, int unpacked) {
        java.io.ByteArrayOutputStream header = new java.io.ByteArrayOutputStream();
        header.writeBytes("-lh0-".getBytes(StandardCharsets.US_ASCII));
        for (int size : new int[] {dump.length, unpacked}) {
            for (int at = 0; at < 4; at++) {
                header.write(size >> (8 * at));
            }
        }
        // the time, the attribute, level 0, and a name of four bytes
        header.writeBytes(new byte[] {0, 0, 0, 0, 0x20, 0, 4});
        header.writeBytes("a.ym".getBytes(StandardCharsets.US_ASCII));
        header.writeBytes(new byte[] {0, 0});
        byte[] said = header.toByteArray();
        int sum = 0;
        for (byte one : said) {
            sum += one & 0xFF;
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(said.length);
        out.write(sum);
        out.writeBytes(said);
        out.writeBytes(dump);
        return out.toByteArray();
    }

    /**
     * Four inputs that ended an invocation with an uncaught exception or a
     * panic end it with a line in both trees: a line feed in a writer
     * through ymxs-json-to-csv (tools.md 7.4), text after a multi through
     * ymxs-merge (8.5), a stored LHA member whose unpacked size is above
     * the bytes after its header (ym.md 2.5, 3.1), and a ROW below 0 (9.3).
     */
    @Test
    void anInputThatCrashedEndsWithALineInBothTrees() throws Exception {
        String json = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        String writer = "\"writer\": \"by hand\"";
        assertTrue(json.contains(writer), "the example has a writer");
        wrongInBothTrees(new Wrong("ymxs-json-to-csv",
                json.replace(writer, "\"writer\": \"by\\nhand\""), UNWRITABLE + "by\\nhand"));

        // the two trees parse with two parsers, and share the prefix alone
        byte[] trailing = (json + "xyz").getBytes(StandardCharsets.UTF_8);
        for (Ran one : List.of(ran(Path.of("bin"), "ymxs-merge", trailing),
                ran(built(), "ymxs-merge", trailing))) {
            assertEquals(1, one.exit(), one.said());
            assertEquals(0, one.out().length, "ymxs-merge leaves standard output empty");
            assertTrue(one.said().startsWith("ymxs-merge: this is not JSON: "), one.said());
        }

        byte[] dump = new byte[4 + 14];
        System.arraycopy("YM3!".getBytes(StandardCharsets.US_ASCII), 0, dump, 0, 4);
        both("ym-to-ymxs", stored(dump, dump.length));
        wrongInBothTrees("ym-to-ymxs", stored(dump, dump.length + 14), 1,
                "this is an archive with a dump inside, and it does not unpack: LHA member"
                        + " is truncated");
        for (String row : List.of("-r-1", "-r-2147483648")) {
            wrongInBothTrees("ym-to-ymxs", file("src/test/resources/packed.ym"), 2,
                    row + " is not a row number", row);
        }
    }

    /** A tune of version 15 of six rows with a run in every kind of column
     *  of runs, the tune of TextTest.RUNS: a register, a sync length, each
     *  column of a timer object and a column of its mapping. */
    private static final String RUNS = """
            {"format":"ymxs","version":15,"tunes":[{"title":"runs","composer":"",
            "writer":"TextTest","rate":50,"rows":6,"repeat":0,
            "sources":[{"name":"square","repeat":0,"values":[13,0]}],
            "transformations":[{"name":"half",
            "entries":[0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7]}],
            "registers":{"r7":[56,-4,62],"r8":[-5,12]},
            "syncs":{"a":[1,0,0,0,0,1]},"syncSteps":{"a":[-2,4,-3]},
            "timerA":{"source":[1,-3,1,-1],"target":[8,-5],"prescaler":[50,-1,100,-3],
            "count":[60,-1,61,-1,62,-1],"timerReset":[1,-3,1,-1],"placeReset":[1,-5],
            "deferred":[-4,1,-1],"mapping":{"r8":[1,-2,0,-2]},"first":[0,-5],
            "last":[1,-5],"stop":[-5,1]}}]}""";

    /**
     * Runs of -1 read and write the same in both trees (json.md 1.9): the
     * tune of a run in every kind of column of runs, of its runs and of its
     * cells, to the one text and the one table; a run past the last row the
     * line of its length, L the cells once the runs are read; an element that
     * is not a whole number the line of the row of its cell; a value below -1
     * in a column of syncs, and in a file of version 12, as that column reads
     * it.
     */
    @Test
    void aRunReadsTheSameInBothTrees() throws Exception {
        byte[] runs = RUNS.getBytes(StandardCharsets.UTF_8);
        String json = new String(both("ymxs-merge", runs), StandardCharsets.UTF_8);
        assertEquals(RUNS.replaceAll("\\s+", ""), json.replaceAll("\\s+", ""),
                "each run writes as one element");
        String cells = cells(RUNS);
        assertTrue(cells.contains("\"r7\":[56,-1,-1,-1,-1,62]"), cells);
        assertArrayEquals(json.getBytes(StandardCharsets.UTF_8),
                both("ymxs-merge", cells.getBytes(StandardCharsets.UTF_8)),
                "the cells write as runs");
        byte[] csv = both("ymxs-json-to-csv", runs);
        assertArrayEquals(csv, both("ymxs-json-to-csv", cells.getBytes(StandardCharsets.UTF_8)),
                "the runs and the cells are one table");
        assertArrayEquals(json.getBytes(StandardCharsets.UTF_8), both("ymxs-csv-to-json", csv));
        both("ymxs-check", runs);
        String whole = ", and this form requires a whole number";
        List<Wrong> wrong = new ArrayList<>();
        for (String[] one : new String[][] {
            {"[56,-4,62]", "[56,-5,62]", "r7 is 7 values long, and the tune has 6 rows"},
            {"[-5,12]", "[-4,12]", "r8 is 5 values long, and the tune has 6 rows"},
            {"[56,-4,62]", "[56,-2147483648]",
                "r7 is 2147483649 values long, and the tune has 6 rows"},
            {"[-2,4,-3]", "[-2,4,-4]", "syncSteps a is 7 values long, and the tune has 6 rows"},
            {"[60,-1,61,-1,62,-1]", "[60,-1,61,-1,62,-2]",
                "Timer A's count is 7 values long, and the tune has 6 rows"},
            {"[1,-2,0,-2]", "[1,-2,0,-3]",
                "Timer A's mapping r8 is 7 values long, and the tune has 6 rows"},
            {"[56,-4,62]", "[56,-4,\"x\"]", "r7 at row 5 is \"x\"" + whole},
            {"[-2,4,-3]", "[-2,4,2.5,-2]", "syncSteps a at row 3 is 2.5" + whole},
            {"[50,-1,100,-3]", "[50,-1,100,-2,\"x\"]",
                "Timer A's prescaler at row 5 is \"x\"" + whole},
            {"[1,-2,0,-2]", "[1,-2,0,1.5,-1]", "Timer A's mapping r8 at row 4 is 1.5" + whole},
            {"[56,-4,62]", "[56,3000000000,-3,62]", "r7 at row 1 is 3000000000" + whole},
            {"[1,0,0,0,0,1]", "[1,0,-2,0,0,1]", "syncs a at row 2 is -2, and a sync is 0 or 1"},
        }) {
            assertTrue(RUNS.contains(one[0]), "the tune has " + one[0]);
            wrong.add(new Wrong("ymxs-check", RUNS.replace(one[0], one[1]), one[2]));
        }
        wrong.add(new Wrong("ymxs-check", """
                {"format":"ymxs","version":12,"tunes":[{"title":"t","composer":"",
                "writer":"TextTest","rate":50,"rows":4,"repeat":1,"sources":[],
                "transformations":[],"registers":{"r7":[56,-2,-1,-1]}}]}""",
                "tune 1: row 1: R7 is 0 to 63, and this row sets it to -2"));
        for (Wrong one : wrong) {
            wrongInBothTrees(one);
        }
    }

    /**
     * A row count below 1 is a tune of no rows (json.md 7.1 step 5, csv.md
     * 4.1 step 4): a column or a row cell of the tune is the line of the
     * form with the count as read, and a tune of no columns is the empty
     * table of SPEC.md 1.11, the same line and exit 1 in both trees.
     */
    @Test
    void aRowCountBelow1IsOneLineInBothTrees() throws Exception {
        String json = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        String csv = new String(file("doc/tunes/example.csv"), StandardCharsets.UTF_8);
        String rows = "\"rows\": 4,";
        String cells = ",50,4,0\n";
        assertTrue(json.contains(rows) && csv.contains(cells), "the example has 4 rows");
        String bare = "{\"format\":\"ymxs\",\"version\":4,\"tunes\":[{\"title\":\"\","
                + "\"composer\":\"\",\"writer\":\"t\",\"rate\":50,\"rows\":-1,"
                + "\"repeat\":null,\"sources\":[]}]}";
        String none = "### multi\nformat,version,tunes\nymxs,4,1\n\n### tune\n"
                + "title,composer,writer,rate,rows,repeat\n,,t,50,-1,\n";
        String empty = "tune 1: the tune has no rows: a clock reads one";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", json.replace(rows, "\"rows\": -1,"),
                        "r0 is 4 values long, and the tune has -1 rows"),
                new Wrong("ymxs-check", json.replace(rows, "\"rows\": -2147483648,"),
                        "r0 is 4 values long, and the tune has -2147483648 rows"),
                new Wrong("ymxs-check", bare, empty),
                new Wrong("ymxs-csv-to-json", csv.replace(cells, ",50,-1,0\n"),
                        "tune 1 sets a row at row 0, and the tune runs -1 rows"),
                new Wrong("ymxs-csv-to-json", csv.replace(cells, ",50,-2147483648,0\n"),
                        "tune 1 sets a row at row 0, and the tune runs -2147483648 rows"),
                new Wrong("ymxs-csv-to-json", none, empty))) {
            wrongInBothTrees(wrong);
        }
    }

    /** A tune has 1 to 1,048,576 rows (SPEC.md 1.4), and a reader reports a
     *  larger count before it builds the rows (json.md 7.1, csv.md 4.1). */
    @Test
    void aRowCountAboveTheMostIsOneLineInBothTrees() throws Exception {
        String json = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        String csv = new String(file("doc/tunes/example.csv"), StandardCharsets.UTF_8);
        for (String rows : List.of("1048577", "2147483647")) {
            String line = "the tune has " + rows + " rows, and a tune has 1 to 1048576";
            String many = json.replace("\"rows\": 4,", "\"rows\": " + rows + ",");
            wrongInBothTrees(new Wrong("ymxs-check", many, line));
            wrongInBothTrees(new Wrong("ymxs-merge", many, line));
            wrongInBothTrees(new Wrong("ymxs-csv-to-json",
                    csv.replace(",50,4,0\n", ",50," + rows + ",0\n"), line));
        }
    }

    /** Input that is not UTF-8 is an error with the line and the first byte
     *  outside it (json.md 8.1, csv.md 5.1): a title of ISO 8859-1, an
     *  encoded surrogate, a character that ends early, and a file of
     *  UTF-16. */
    @Test
    void inputThatIsNotUtf8IsOneLineInBothTrees() throws Exception {
        byte[] json = file("doc/tunes/example.json");
        byte[] csv = file("doc/tunes/example.csv");
        String line = "this is not UTF-8: line ";
        for (String tool : List.of("ymxs-check", "ymxs-json-to-csv", "ymxs-merge",
                "ymxs-csv-to-json")) {
            byte[] tune = tool.equals("ymxs-csv-to-json") ? csv : json;
            wrongInBothTrees(tool, after(tune, 3, 0xE9, 't'), 1, line + "4 has the byte E9");
            wrongInBothTrees(tool, after(tune, 1, 0xC3, 0xA9, 0xED, 0xA0, 0x80), 1,
                    line + "2 has the byte ED");
            wrongInBothTrees(tool, after(tune, 0, 0xF0, 0x9F, 0x8E), 1, line + "1 has the byte F0");
            wrongInBothTrees(tool, new String(tune, StandardCharsets.UTF_8)
                    .getBytes(StandardCharsets.UTF_16), 1, line + "1 has the byte FE");
            wrongInBothTrees(tool, new byte[] {'a', '\n', (byte) 0xE2, (byte) 0x82}, 1,
                    line + "2 has the byte E2");
        }
    }

    /** {@code file} with {@code bytes} after its first {@code lines} line
     *  feeds. */
    private static byte[] after(byte[] file, int lines, int... bytes) {
        int at = 0;
        for (int seen = 0; seen < lines; at++) {
            if (file[at] == '\n') {
                seen++;
            }
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.write(file, 0, at);
        for (int one : bytes) {
            out.write(one);
        }
        out.write(file, at, file.length - at);
        return out.toByteArray();
    }

    /** A YM6! dump of two frames of silence, with a name and an author of
     *  one byte a character (ym.md 2.3). */
    private static byte[] ym6(String name, String author) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.writeBytes("YM6!LeOnArD!".getBytes(StandardCharsets.US_ASCII));
        // 2 frames, attributes 0, 0 samples, a clock of 2,000,000, 50 Hz,
        // loop 0 and extra data 0, each field most significant byte first
        out.writeBytes(new byte[] {0, 0, 0, 2, 0, 0, 0, 0, 0, 0, 0, 0x1E, (byte) 0x84,
            (byte) 0x80, 0, 50, 0, 0, 0, 0, 0, 0});
        for (String text : new String[] {name, author, ""}) {
            out.writeBytes(text.getBytes(StandardCharsets.ISO_8859_1));
            out.write(0);
        }
        for (int frame = 0; frame < 2; frame++) {
            byte[] registers = new byte[16];
            registers[7] = 0x3F;
            registers[13] = (byte) 0xFF;
            out.writeBytes(registers);
        }
        out.writeBytes("End!".getBytes(StandardCharsets.US_ASCII));
        return out.toByteArray();
    }

    /**
     * Inputs on which the Go tree departed from the documents, read the same
     * in both trees: the columns of a JSON start in the order of json.md 7.1
     * step 8; a root, tune or source that is not an object (json.md 8.2); a
     * CSV {@code repeat} cell at its source block (csv.md 4.1 step 5); a
     * cell or a table name as read (csv.md 5.1); a character outside the
     * Basic Multilingual Plane counted as two (tools.md 1.7); and a dump's
     * name, author and opening bytes (tools.md 9.4, ym.md 3).
     */
    @Test
    void theGoTreeReadsAsTheDocumentsDefine() throws Exception {
        String json = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        String csv = new String(file("doc/tunes/example.csv"), StandardCharsets.UTF_8);
        String target = "\"target\": [8,-3],\n";
        String source = "\"source\": [1,-3]";
        String tunes = "\"tunes\": [";
        String sources = "\"sources\": [";
        String start = "0,1,8,50,60,1,1";
        for (String each : List.of(target, source, tunes, sources)) {
            assertTrue(json.contains(each), "the example has " + each);
        }
        assertTrue(csv.contains(start) && csv.contains("square 13,0")
                && csv.contains("### timerA"), "the example starts on timerA");
        String whole = ", and this form requires a whole number";
        List<Wrong> wrong = new ArrayList<>(List.of(
                new Wrong("ymxs-check", json.replace(target, "").replace(source,
                        "\"source\": [5,-3]"), "tune 1: row 0: Timer A: a start of source"
                        + " 5, and the tune has 1\ntune 1: row 0: Timer A: a start of no target,"
                        + " and this timer keeps none"),
                new Wrong("ymxs-check", json.replace(tunes, tunes + "5, "),
                        "rows is null" + whole),
                new Wrong("ymxs-check", json.replace(tunes, tunes + "[], "),
                        "rows is null" + whole),
                new Wrong("ymxs-check", json.replace(sources, sources + "null, "),
                        "values is null, and this form requires an array"),
                new Wrong("ymxs-check", json.replace(sources, sources + "[], "),
                        "values is null, and this form requires an array"),
                new Wrong("ymxs-csv-to-json", csv.replace("square 13,0", "square 13,x")
                        .replace("row,value\n0,13\n", "row,value\n0,y\n"),
                        "repeat is \"x\"" + whole),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,1,8,50,\"6\"\"0\",1,1"),
                        "count is \"6\"0\"" + whole),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,1,8,50,6\\0,1,1"),
                        "count is \"6\\0\"" + whole),
                new Wrong("ymxs-csv-to-json", csv.replace(start, "0,1,8,50,6\u00010,1,1"),
                        "count is \"6\u00010\"" + whole),
                new Wrong("ymxs-csv-to-json", csv.replace("### timerA", "### timerQ\"\\"),
                        "tune 1 opens a \"### timerQ\"\\\" table, and a timer is timerA to"
                                + " timerD"),
                new Wrong("ymxs-csv-to-json", csv.replace("### timerA", "### ti\\m\"er"),
                        "tune 1 opens a \"### ti\\m\"er\" table, which this form does not"
                                + " have")));
        for (String root : List.of("[1,2]", "5", "null", "\"x\"")) {
            wrong.add(new Wrong("ymxs-check", root, "format is null, and this form requires a"
                    + " text"));
        }
        for (Wrong one : wrong) {
            wrongInBothTrees(one);
        }

        String title = "\"title\": \"Four rows, one square\"";
        assertTrue(json.contains(title), "the example has a title");
        byte[] wide = json.replace(title, "\"title\": \"a \uD83C\uDFB5 tune\"")
                .getBytes(StandardCharsets.UTF_8);
        byte[] tables = both("ymxs-json-to-csv", wide);
        both("ymxs-csv-to-json", tables);
        String said = ran(Path.of("bin"), "ymxs-json-to-csv", wide).said();
        int counted = new String(wide, StandardCharsets.UTF_8).length();
        assertTrue(said.contains(counted + " characters in"), "the character outside the"
                + " plane counts two: " + said);

        byte[] dump = ym6("a \"q\" \\ b\u0001", "\u00e9t\u00e9");
        both("ym-to-ymxs", dump);
        String read = ran(Path.of("bin"), "ym-to-ymxs", dump).said();
        assertTrue(read.contains("YM6! \"a \"q\" \\ b\u0001\" by \"\u00e9t\u00e9\", 2 rows"),
                read);
        byte[] opening = "a\"\\\u0001\u00ffxyz0123".getBytes(StandardCharsets.ISO_8859_1);
        wrongInBothTrees("ym-to-ymxs", opening, 1, "not a YM3!, YM3b, YM5! or YM6! dump: it"
                + " opens with \"a\"\\\u0001\"");
    }

    /** A file with a byte order mark at its start (json.md 1.3, csv.md
     *  1.2) through the four tools that read one: the output is that of
     *  the file without the mark, and ymxs-check writes the text it read. */
    @Test
    void aByteOrderMarkIsSkippedInBothTrees() throws Exception {
        byte[] json = file("doc/tunes/example.json");
        byte[] csv = file("doc/tunes/example.csv");
        assertArrayEquals(both("ymxs-json-to-csv", json), both("ymxs-json-to-csv", marked(json)));
        assertArrayEquals(both("ymxs-csv-to-json", csv), both("ymxs-csv-to-json", marked(csv)));
        assertArrayEquals(both("ymxs-merge", json), both("ymxs-merge", marked(json)));
        assertArrayEquals(marked(json), both("ymxs-check", marked(json)));
    }

    /** A CSV file as a spreadsheet saves it (csv.md 1.2 to 2.1), with an
     *  unnamed source that plays once, its row commas alone: the output is
     *  that of the file it opened; and two errors of such a file. */
    @Test
    void aFileASpreadsheetSavedReadsTheSameInBothTrees() throws Exception {
        String csv = new String(file("doc/tunes/example.csv"), StandardCharsets.UTF_8);
        String unnamed = csv.replaceFirst("(### source\nname,repeat\n)[^\n]*\n", "$1,\n");
        assertTrue(unnamed.contains("\n,\n"), unnamed);
        for (String one : List.of(csv, unnamed)) {
            String saved = one.lines().map(line -> line + ",,\r\n")
                    .reduce("", String::concat);
            assertArrayEquals(both("ymxs-csv-to-json", one.getBytes(StandardCharsets.UTF_8)),
                    both("ymxs-csv-to-json", marked(saved.getBytes(StandardCharsets.UTF_8))));
        }
        wrongInBothTrees("ymxs-csv-to-json", "###,,\r\n".getBytes(StandardCharsets.UTF_8), 1,
                "a table with no name: ###,,");
        wrongInBothTrees("ymxs-csv-to-json", "a,\r\n".getBytes(StandardCharsets.UTF_8), 1,
                "a row before any table opens: a,");
    }

    /** A file with the three bytes of the mark before it. */
    private static byte[] marked(byte[] file) {
        byte[] out = new byte[file.length + 3];
        out[0] = (byte) 0xEF;
        out[1] = (byte) 0xBB;
        out[2] = (byte) 0xBF;
        System.arraycopy(file, 0, out, 3, file.length);
        return out;
    }

    @Test
    void anEmptyInputIsOneFaultInBothTrees() throws Exception {
        for (String tool : TOOLS) {
            Ran java = ran(Path.of("bin"), tool, new byte[0]);
            Ran go = ran(built(), tool, new byte[0]);
            assertEquals(1, java.exit(), tool + " reads an empty input: " + java.said());
            assertEquals(java.exit(), go.exit(), tool + " exits the same: " + go.said());
            assertEquals(java.said(), go.said(), tool + " reports the same");
        }
    }

    /**
     * A text that is no JSON at all. json.md 8.1 has the line as
     * {@code this is not JSON: } and the parser's report after it, and the
     * two trees parse with two parsers, so they share the prefix alone.
     */
    @Test
    void aTextThatIsNotJsonIsOneConditionInBothTrees() throws Exception {
        byte[] junk = "xyz".getBytes();
        for (String tool : READ_JSON) {
            Ran java = ran(Path.of("bin"), tool, junk);
            Ran go = ran(built(), tool, junk);
            assertEquals(1, java.exit(), tool + " reads no such input: " + java.said());
            assertEquals(java.exit(), go.exit(), tool + " exits the same: " + go.said());
            for (Ran one : List.of(java, go)) {
                assertTrue(one.said().contains("this is not JSON: "),
                        tool + " reports \"" + one.said() + '"');
            }
        }
    }

    @Test
    void anUnknownFlagIsOneFaultInBothTrees() throws Exception {
        for (String tool : TOOLS) {
            Ran java = ran(Path.of("bin"), tool, new byte[0], "-zz");
            Ran go = ran(built(), tool, new byte[0], "-zz");
            assertEquals(2, java.exit(), tool + " reads -zz: " + java.said());
            assertEquals(java.exit(), go.exit(), tool + " exits the same: " + go.said());
            assertEquals(java.said(), go.said(), tool + " reports the same");
        }
    }

    @Test
    void aWrongInputIsWrongInBothTrees() throws Exception {
        byte[] nonsense = "not a file of any of these".getBytes();
        for (String tool : TOOLS) {
            Ran java = ran(Path.of("bin"), tool, nonsense);
            Ran go = ran(built(), tool, nonsense);
            assertEquals(1, java.exit(), tool + " reads no such input: " + java.said());
            assertEquals(java.exit(), go.exit(), tool + " exits the same: " + go.said());
            assertArrayEquals(java.out(), go.out(), tool + " writes the same bytes");
        }
    }
}
