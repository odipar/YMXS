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
import org.junit.jupiter.api.io.TempDir;

import org.ymxs.Generated;
import org.ymxs.Json;
import org.ymxs.Text;
import org.ymxs.YMXS;

/**
 * Compares the Java tools with the Go tools (doc/tools.md 11). For the same
 * input both must have the same output, byte for byte, the same exit code,
 * and the same error line.
 *
 * <p>The tools run as a user runs them, with the input on standard input.
 *
 * <p>The test is skipped where Go is not installed or the Java tools are not
 * built.
 */
final class ParityTest {

    /** The names of the five tools. */
    private static final List<String> TOOLS = List.of("ym-to-ymxs", "ymxs-check",
            "ymxs-csv-to-json", "ymxs-json-to-csv", "ymxs-merge");

    /** The tools that read JSON. Only these have the errors of json.md 8.1. */
    private static final List<String> READ_JSON =
            List.of("ymxs-check", "ymxs-json-to-csv", "ymxs-merge");

    /** The message of tools.md 7.4 for a text that CSV cannot have, read from
     *  the document (csv.md 5.4). */
    private static final String UNWRITABLE = unwritable();

    /** Reads that message: the indented line below the heading of tools.md
     *  7.4, without the name of the tool and without {@code <value>}. */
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

    /** The directory for the files of the runs. It is deleted after the
     *  tests. */
    private static Path folder = Path.of("target");

    /** The directory of the Go tools, which are built once for all tests
     *  here. */
    private static @Nullable Path built;

    @BeforeAll
    static void buildTheGoTree(@TempDir Path made) throws IOException, InterruptedException {
        folder = made;
        Assumptions.assumeTrue(onThePath("go"), "no go on the path");
        Assumptions.assumeTrue(PipeTest.theToolsAreBuilt(), "the Java tools are not built");
        Path into = Files.createDirectory(folder.resolve("go"));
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

    /** The result of one run. */
    private record Ran(int exit, byte[] out, String said) { }

    /** Runs {@code tool} with the input {@code in}, from the directory
     *  {@code where}. The report goes to a file, since a long one would fill
     *  the pipe and stop the tool. */
    private static Ran ran(Path where, String tool, byte[] in, String... flags)
            throws IOException, InterruptedException {
        Path input = Files.createTempFile(folder, "in", ".bin");
        Path report = Files.createTempFile(folder, "said", ".txt");
        Files.write(input, in);
        List<String> command = new ArrayList<>(List.of(where.resolve(tool).toString()));
        command.addAll(List.of(flags));
        Process ran = new ProcessBuilder(command).redirectInput(input.toFile())
                .redirectError(report.toFile()).start();
        byte[] out = ran.getInputStream().readAllBytes();
        int exit = ran.waitFor();
        return new Ran(exit, out, new String(Files.readAllBytes(report)));
    }

    /** Runs the same call with both tools, checks that the results are equal,
     *  and returns the output. */
    private static byte[] both(String tool, byte[] in, String... flags) throws Exception {
        Ran java = ran(Path.of("bin"), tool, in, flags);
        Ran go = ran(built(), tool, in, flags);
        assertEquals(java.exit(), go.exit(), tool + " exits the same: " + java.said()
                + " | " + go.said());
        assertArrayEquals(java.out(), go.out(), tool + " writes the same bytes");
        assertEquals(java.said(), go.said(), tool + " reports the same");
        return java.out();
    }

    /** The output and the report are UTF-8 in every locale (tools.md 1.7).
     *  The dump has an author with two accented letters, and the locale is C.
     */
    @Test
    void aTextOutsideAsciiIsUtf8InTheLocaleC() throws Exception {
        Path input = Path.of("go/cases/input/ym6-texts.ym");
        byte[] want = both("ym-to-ymxs", Files.readAllBytes(input));
        for (Path where : List.of(Path.of("bin"), built())) {
            Path said = Files.createTempFile(folder, "said", ".txt");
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

    /** A square wave that starts, changes, stops, and starts again at the
     *  repeat row. Each operation sets only the fields that its timer does
     *  not have already (tools.md 9.1). */
    @Test
    void aDumpOfAnEffectReadsTheSameInBothTrees() throws Exception {
        byte[] dump = org.ymxs.ym.Dumps.lean().bytes();
        both("ym-to-ymxs", dump, "-r8");
        both("ym-to-ymxs", dump);
        both("ym-to-ymxs", dump, "-r");
    }

    /** The option -r of ym-to-ymxs (tools.md 9.2, 9.3). A second option, or a
     *  ROW that is not a number from 0 to 2147483647, is reported before the
     *  input is read, and a ROW past the last row after it. */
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

    /** The progress line says where the loop frame of the dump is past the
     *  last row, unless an option selects the repeat row. It has one count
     *  for all dropped slots (tools.md 9.4). */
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

    /** Both tools pass the shared cases of go/cases, which compare the exit
     *  code, the output and the report (tools.md 11.4). */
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

    /** The indented line of tools.md that begins with {@code start}. */
    private static String line(String start) throws IOException {
        return Files.readString(Path.of("doc/tools.md")).lines()
                .filter(one -> one.startsWith("    " + start)).findFirst().orElseThrow()
                .strip();
    }

    /** Each name of the help flag writes the help and exits with 0, before
     *  any other argument is read (tools.md 3.8). Any other flag is the error
     *  of tools.md 3.2 or 9.2. */
    @Test
    void theHelpAndAWrongFlagAreTheSameInBothTrees() throws Exception {
        for (String tool : List.of("ym-to-ymxs", "ymxs-check", "ymxs-csv-to-json",
                "ymxs-json-to-csv", "ymxs-merge")) {
            for (List<String> flags : List.of(List.of("-help"), List.of("-h"),
                    List.of("-zz", "--help"))) {
                assertArrayEquals(Help.text(tool),
                        both(tool, new byte[0], flags.toArray(String[]::new)));
                assertEquals(0, ran(built(), tool, new byte[0],
                        flags.toArray(String[]::new)).exit());
            }
            for (String flag : List.of("-version", "--version")) {
                assertEquals(tool + " " + Help.version() + "\n", new String(
                        both(tool, new byte[0], flag), StandardCharsets.UTF_8));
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

    /** Every JSON tune in the documents. They are searched for, so that a new
     *  one is tested too. */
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

    /** The option -unheard of every tool except ym-to-ymxs (tools.md 3.9), on
     *  generated tunes and those of two files. ymxs-check writes the filtered
     *  tunes, and the other tools convert or merge those. */
    @Test
    void theFilterForUnheardPeriodsIsTheSameInBothTrees() throws Exception {
        List<YMXS.Tune> tunes = new ArrayList<>(Generated.tunes(400, 5).tunes());
        for (String named : List.of("hydrophobic.ymxs", "two-tunes.json")) {
            tunes.addAll(Text.read(new String(file("doc/tunes/" + named),
                    StandardCharsets.UTF_8)).tunes());
        }
        byte[] json = Text.write(new YMXS.Multi(tunes)).getBytes(StandardCharsets.UTF_8);
        byte[] heard = both("ymxs-check", json, "-unheard");
        assertArrayEquals(heard, both("ymxs-merge", json, "-unheard"));
        assertArrayEquals(both("ymxs-json-to-csv", heard),
                both("ymxs-json-to-csv", json, "-unheard", "-silent"));
        assertArrayEquals(heard, both("ymxs-csv-to-json", both("ymxs-json-to-csv", json),
                "-unheard"));

        java.util.regex.Matcher line = java.util.regex.Pattern.compile(
                "(?m)^ymxs-check: ([0-9]+) period values of silent voices left out$")
                .matcher(ran(built(), "ymxs-check", json, "-unheard").said());
        assertTrue(line.find() && Integer.parseInt(line.group(1)) > 400, "few values left out");
        assertTrue(ran(built(), "ymxs-check", heard, "-unheard").said()
                .contains("ymxs-check: 0 period values of silent voices left out"));
        both("ym-to-ymxs", new byte[0], "-unheard");
        assertEquals(2, ran(built(), "ym-to-ymxs", new byte[0], "-unheard").exit());
    }

    /** A count of 1 has a singular noun (tools.md 1.4): for a tune of one
     *  row, and for a dump of one frame. */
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
     * Values that once were an error in only one of the two: a JSON number
     * outside 32 bits (json.md 1.4), a {@code repeat} of -1 (SPEC.md 1.11),
     * and a CSV reset that is not 1 or empty (csv.md 3.9, 5.1).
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
        for (String each : List.of(tuneRepeat, sourceRepeat, "\"version\": " + Json.ONE_COLUMN + ",",
                "\"rows\": 4,", "\"rate\": 50,")) {
            assertTrue(json.contains(each), "the example has " + each);
        }
        assertTrue(csv.contains(start) && csv.contains(retune), "the example starts and retunes");
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", json.replace("\"version\": " + Json.ONE_COLUMN + ",",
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

    /** A tune of version 3 in CSV, with one value a row and target R8. */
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

    /** An input with an error, and the line that a tool reports for it. */
    private record Wrong(String tool, String in, String line) { }

    /**
     * In version 3 a source has one value a row and a target is 0 to 13
     * (json.md 2.4). Other values are an error of the form, in JSON and in
     * CSV (json.md 8.1, csv.md 5.1).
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

    /** The highest target is 24 in version 4, 27 in version 10 and 30 in
     *  version 15. A higher one is an error of the form (json.md 8.1, csv.md
     *  5.1). */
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
                "\n1,0,31,4,"), "target 31, and version 15 reaches 0 to 30"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables(thirteen, 12).replace(
                "\n1,0,25,", "\n1,0,30,"), "target 30, and version 12 reaches 0 to 27"));
    }

    /**
     * A deferred start (SPEC.md 3.5). With R8 set at rows 5 and 6, the check
     * of {@code doc/tunes/deferred.json} finds that the square runs until row
     * 6 and the fall from there on (6.3, 6.4). A file of version 4 has no
     * {@code deferred} column, so it is skipped there. In version 12 a start
     * without it is an error (json.md 2.4, 8.1; csv.md 5.2).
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
     * The errors of a cut (SPEC.md 1.12), in {@code doc/tunes/cut.json} with
     * three changes: the start has a cut that ends at row 40 of 32, row 1 a
     * cut from row 17 to row 2, and row 2 a cut that ends at row 33. With a
     * stop before the last change of the cut, the change sets values that the
     * timer keeps, and the check reports only the stop after it (SPEC.md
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
     * Copy from frame (SPEC.md 3.8), with the tune
     * {@code copy-from-frame.json} of the conformance kit. The test converts
     * it to CSV and back and checks it. Then it tries its errors (1.11,
     * 3.8.4), the warnings of a start that comes before the rows set its
     * registers (6.5), and source 0 in version 8, which is an error of the
     * form (json.md 2.4, 8.1; csv.md 3.10, 5.1).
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
        for (String each : List.of(entries, r9, last, target, "\"version\": " + Json.ONE_COLUMN)) {
            assertTrue(json.contains(each), "the tune has " + each);
        }
        assertTrue(csv.contains("ymxs," + Json.ONE_COLUMN + ",1")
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

    /** The syncs of a row and the targets with a sync, with a tune of the
     *  conformance kit: to CSV and back, the check, and each error of the
     *  form (json.md 2.4, 5.4, csv.md 3.8, SPEC.md 3.9). */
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
                csv.replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,9,1"),
                "syncA, and version 9 has no syncs"));
        wrongInBothTrees(new Wrong("ymxs-check", json.replace(a,
                "\"a\": [1,0,0,0,0,1,1,2],"), "syncs a at row 7 is 2, and a sync is 0 or 1"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", csv.replace(zero,
                "0,200,1,100,0,50,2,,56,15,15,15,,,,1,1,3\n"),
                "syncC at row 0 is 3, and a sync is 1 or empty"));
    }

    /** Sync lengths, with a tune of the conformance kit in version 12. Both
     *  read it as the lengths that its rows set. The test also has each error
     *  of the form, and lengths outside 1 to 16 (json.md 2.4, 5.5, csv.md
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
                csv.replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,11,1"),
                "syncStepsA, and version 11 has no sync lengths"));
        wrongInBothTrees(new Wrong("ymxs-check", json.replace(a,
                "\"a\": [-1,2,8,1,3,1,-1,17],"),
                "tune 1: row 7: a sync length of 17 for voice A: a sync is 1 to 16 steps"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", csv.replace(four,
                "4,,,,,,,,,,,,,,,1,1,x,8,\n"),
                "syncStepsA is \"x\", and this form requires a whole number"));
        // the repeat row sets the length where the last row has another one,
        // so that the loop sounds the same each time (json.md 5.5)
        String looped = new String(both("ymxs-merge", new String(kit, StandardCharsets.UTF_8)
                .replace("\"a\": [1,2,8,1,3,1,1,1],", "\"a\": [1,2,8,1,3,1,1,5],")
                .getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        assertTrue(looped.contains("\"a\": [1,2,8,1,3,1,-1,5],"), looped);
    }

    /** Claims and restores, with a tune of the conformance kit: to CSV and
     *  back, the check, and each error of the form and of the tune (json.md
     *  2.4, 6.2, csv.md 3.10, SPEC.md 1.11). */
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
                + Json.ONE_COLUMN, "\"version\": 13"), "timerC claimRestore, and version 13 has no"
                + " claims"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json",
                csv.replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,13,1"),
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

    /** The same tune in version 14, which has the columns {@code claim} and
     *  {@code restore}. Both read it as {@code json}, the tune in the current
     *  version. A column of the other version is an error (json.md 2.4,
     *  csv.md 3.10). */
    private static void aFileOfVersion14ReadsTheSameInBothTrees(String json, String csv)
            throws Exception {
        String columns = "\"claim\": [-1,1,-3,1],\n        \"restore\": [-3,1,-2]";
        String fourteen = json.replace("\"version\": " + Json.ONE_COLUMN, "\"version\": 14")
                .replace("\"claimRestore\": [-1,1,-1,2,-1,1]", columns)
                .replace("\"claimRestore\": [-2,3,-3]",
                        "\"claim\": [-2,1,-3],\n        \"restore\": [-2,1,-3]");
        String tables = csv.replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,14,1")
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
        wrongInBothTrees(new Wrong("ymxs-check", json.replace("\"version\": " + Json.ONE_COLUMN,
                "\"version\": 14"),
                "timerC claimRestore, and version 14 has claim and restore"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables.replace("ymxs,14,1",
                "ymxs,15,1"), "timerC claim, and version 15 has claimRestore"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables.replace("ymxs,14,1",
                "ymxs,15,1").replace("stop,claim,restore\n", "stop,other,restore\n"),
                "timerC restore, and version 15 has claimRestore"));
        wrongInBothTrees(new Wrong("ymxs-csv-to-json", csv.replace("ymxs," + Json.ONE_COLUMN
                + ",1", "ymxs,14,1"),
                "timerC claimRestore, and version 14 has claim and restore"));
    }

    /** The even syncs of version 11. Both read an even sync as a sync length
     *  of 2, and write the tune in the current version (json.md 2.4, csv.md
     *  3.10). */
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

    /** The first {@code entries} entries of the transformation {@code half},
     *  which divides by 2. */
    private static String halves(int entries) {
        StringBuilder out = new StringBuilder();
        for (int key = 0; key < entries; key++) {
            out.append(key > 0 ? "," : "").append(key / 2);
        }
        return out.toString();
    }

    /** A tune of version 7 in JSON. Row 0 starts a square on R8 with
     *  transformation 1, {@code half} with 256 entries. Row 1 is a remap to
     *  the identity. */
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
     * Transformations (SPEC.md 3.6; json.md 3.7, 6.7; csv.md 3.9, 3.11), with
     * {@code doc/tunes/fade.json} and {@code transformations.json} of the
     * conformance kit: the check, to CSV and back, and a merge of the two. In
     * the second file the transformations are not in the order of their
     * numbers, and the output has them in that order (json.md 3.4, 6.9). A
     * transformation with an empty name is the row {@code ""} in CSV (csv.md
     * 2.5, 6.4).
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
     * The errors of json.md 8.1 that came with version 7. The message has the
     * value as it is in the file. A file of version 6 has no transformations
     * and no mapping, so both are skipped there (json.md 2.4). A
     * transformation whose name has a line feed or a carriage return is the
     * error of tools.md 7.4, with {@code \n} or {@code \r} in the message.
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
                new Wrong("ymxs-check", json.replace("\"version\":7", "\"version\":18"),
                        "version 18, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15,"
                                + " 16 or 17"),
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

    /** The {@code transformations} of {@code SEVEN_JSON} with one
     *  transformation: {@code name}, with {@code entries}. */
    private static String transformation(String name, String entries) {
        return "\"transformations\":[{\"name\":\"" + name + "\",\"entries\":[" + entries
                + "]}],";
    }

    /**
     * The errors of transformations and mappings (SPEC.md 1.11, 1.12): a
     * wrong number of entries, a wrong entry, a key past the last entry, a
     * mapped value too large for its register, and a remap before or after
     * the starts on its timer. In version 7 a mapping with another number of
     * parts than a target of its timer has values is an error of the form,
     * reported for the first such row.
     *
     * <p>Where the number of entries is wrong, the keys are not checked. For
     * a start the errors of the keys come before those of the mapped values.
     * For a remap an error is reported once for each connection, in row
     * order, with the row of the start. Tables of 255 entries, and two tables
     * of different sizes with the same name, are correct.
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

    /** A tune of version 7 in JSON. The sources {@code a} and {@code b} both
     *  have one row of 16. They start on R8 at rows 0 and 1. Row 2 is a remap
     *  to {@code half} with 16 entries, and row 3 starts {@code a} again. */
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
     * What a message begins with, and which entries are checked (SPEC.md
     * 1.12). An error in a transformation begins with its number and name,
     * and the errors are in the order of the numbers (1.9), also where the
     * file has another order. An error in a value of a remap begins with the
     * row of the start that it belongs to. Two sources with equal rows and
     * different names each have a line, at their first start. In the last
     * case the table has 16 entries and entry 1 is 300, and its values are
     * checked at the start and at the remap.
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

    /** A tune in JSON that repeats to row 1, with {@code rows} rows and these
     *  columns on Timer A. Source 1 has the values 15 and 0, source 2 has 3
     *  and 0, and source 3 has two values a row. The transformation has four
     *  entries. */
    private static String looping(int rows, String columns) {
        return """
                {"format":"ymxs","version":VERSION,"tunes":[{"title":"","composer":"",
                "writer":"t","rate":50,"rows":ROWS,"repeat":1,
                "sources":[{"name":"square","repeat":0,"values":[15,0]},
                {"name":"low","repeat":0,"values":[3,0]},
                {"name":"pair","repeat":0,"values":[[1,2],[3,4]]}],
                "transformations":[{"name":"four","entries":[0,5,10,15]}],
                "timerA":{COLUMNS}}]}
                """.replace("VERSION", Integer.toString(Json.VERSION))
                .replace("ROWS", Integer.toString(rows)).replace("COLUMNS", columns);
    }

    /**
     * A row that leaves a field out can have an error in the loop only
     * (SPEC.md 1.11, 1.12): a rate, a source of another width than its
     * target, a key, and a key of a start that a change of the mapping is
     * checked against. Each tune is an error in JSON and in CSV. Where it
     * plays once it is correct.
     */
    @Test
    void anErrorOfTheLoopIsOneLineInBothTrees() throws Exception {
        String clock = ",\"prescaler\":[200,-2],\"count\":[100,-2]";
        String prefix = "tune 1: row 1, after the wrap: Timer A: ";
        for (Wrong wrong : List.of(
                new Wrong("ymxs-check", looping(3, "\"source\":[1,-2],\"target\":[8,-2],"
                        + "\"prescaler\":[200,-1,4],\"count\":[1,1,100]"),
                        prefix + "a rate of 614400 ticks a second: a 68000 at 8 MHz enters an"
                                + " interrupt and leaves it in 64 cycles, so 125000 a second is"
                                + " every cycle it has"),
                new Wrong("ymxs-check", looping(3, "\"source\":[1,1,3],\"target\":[8,-1,14]"
                        + clock), prefix + "a source of 1 values a row on setToneA, which"
                                + " reads 2"),
                new Wrong("ymxs-check", looping(3, "\"source\":[1,1,2],\"target\":[8,-2]"
                        + clock + ",\"mapping\":{\"r8\":[-2,1]}"),
                        prefix + "a source on setR8 whose row 0 is 15, and a key is 0 to 3"),
                new Wrong("ymxs-check", looping(5, "\"source\":[1,1,-1,2,-1],"
                        + "\"target\":[8,-2,9,-1],\"prescaler\":[200,-4],"
                        + "\"count\":[100,-4],\"mapping\":{\"r9\":[-2,1,-1,0]}"),
                        "tune 1: row 2, after the wrap: Timer A: start of row 1: a source on"
                                + " setR9 whose row 0 is 15, and a key is 0 to 3"))) {
            wrongInBothTrees(wrong);
            String once = wrong.in().replace("\"repeat\":1,", "\"repeat\":null,");
            both("ymxs-check", once.getBytes(StandardCharsets.UTF_8));
            String csv = new String(both("ymxs-json-to-csv",
                    once.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
            String looped = csv.replace(",50,3,\n", ",50,3,1\n")
                    .replace(",50,5,\n", ",50,5,1\n");
            assertEquals(csv.length() + 1, looped.length(), csv);
            wrongInBothTrees(new Wrong("ymxs-csv-to-json", looped, wrong.line()));
        }
    }

    /**
     * An effect that row 3 starts goes on in the loop, where the first pass
     * does not have it on rows 1 and 2 (SPEC.md 6.3 step 7): row 2 sets its
     * register, row 2 syncs its voice, or Timer B starts on its register.
     */
    @Test
    void aWarningOfTheLoopIsOneLineInBothTrees() throws Exception {
        String late = "\"source\":[-3,1],\"target\":[-3,8],\"prescaler\":[-3,200],"
                + "\"count\":[-1,99,-1,100]";
        String timerA = "\"timerA\":";
        for (String json : List.of(
                looping(4, late).replace(timerA, "\"registers\":{\"r8\":[-2,12,-1]}," + timerA),
                looping(4, late.replace("[-3,1]", "[-3,3]").replace("[-3,8]", "[-3,14]"))
                        .replace(timerA, "\"syncs\":{\"a\":[0,0,1,0]}," + timerA),
                looping(4, late).replace(timerA, "\"timerB\":{\"source\":[-1,1,-2],"
                        + "\"target\":[-1,8,-2],\"prescaler\":[-1,200,-2],"
                        + "\"count\":[-1,100,-2],\"stop\":[-2,1,-1]}," + timerA))) {
            byte[] in = json.getBytes(StandardCharsets.UTF_8);
            both("ymxs-check", in);
            String said = ran(built(), "ymxs-check", in).said();
            assertTrue(said.contains(", after the wrap: Timer ")
                    && said.endsWith("ymxs-check: 1 warning\n"), said);
        }
    }

    /** A tune of version 7 in JSON with errors in the remaps on Timers A, B
     *  and D. Each timer has several targets and sources. One source starts
     *  at two rows, a remap comes before a later start, and some rows have
     *  equal mappings. Entry k of {@code big} is k, for 256 entries. */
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
     * In version 7 a remap must fit every start on its timer, at any row:
     * part i is for value i of each target. The first one that does not is an
     * error of the form (json.md 8.1). Here it is the remap of row 1 on Timer
     * A, which has one part, while row 2 starts setToneA.
     */
    @Test
    void aRemapOfAnotherNumberOfPartsIsOneLineInBothTrees() throws Exception {
        wrongInBothTrees("ymxs-check", REMAPPED.getBytes(StandardCharsets.UTF_8), 1,
                "row 1: Timer A: a mapping of 1 parts on setToneA, which reads 2");
    }

    /**
     * {@link #REMAPPED} in version 13, where a mapping has a part for each
     * register. On Timer A the changes set {@code up} for R8, and at row 6
     * {@code V15} for R1. On Timer B they set {@code V15} for R9 and
     * {@code big} for R8. On Timer D they set {@code up} and {@code V15} in
     * turn, each for R8 and R10. Each start sets the identity for every
     * register of its target.
     */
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
     * A change of the mapping must fit every start on its timer, at any row
     * (SPEC.md 1.12). Each source is checked once with each target, at the
     * row of its first start, in the order of the source rows and values. A
     * register that the change lists has its new part, and any other the part
     * it has at that start. Timer A has two starts, B two and D four, with
     * five targets. CheckTest checks the same tune, built in code.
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
     * A name with a line feed or a carriage return in it is written with
     * {@code \n} or {@code \r}, so that a message is always one line (SPEC.md
     * 1.12; json.md 8.1, csv.md 5.1). The JSON cases are names in errors of a
     * transformation, a source and a value, and in the warnings of a source
     * and a transformation that no row uses. ymxs-json-to-csv reports the
     * error in the tune before that of tools.md 7.4. In CSV a line feed ends
     * the line (csv.md 2.6), so its cases have a carriage return.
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
            // the message has the character as its JSON escape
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
     * A start whose source has another number of values than its target is an
     * error of the form (json.md 8.1, csv.md 5.1). It is reported after an
     * error in another column of the start (json.md 7.1 step 8, csv.md 4.1
     * step 6), and before a register value that is too large in the same row
     * (SPEC.md 3.2.1). A source without rows counts as one value a row
     * (json.md 4.2, csv.md 3.6). In CSV that is a source with an empty
     * {@code value} block, or without one.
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
     * The errors of csv.md 5.1 that came with version 7. White space is as
     * Unicode defines it, so U+00A0 separates the pairs of a mapping and can
     * follow a number, and a number has only the digits 0 to 9 (csv.md 1.3,
     * 1.7). The reader accepts any number of entries, and the check reports
     * one outside 1 to 256 (csv.md 3.12; SPEC.md 1.11).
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
                        csv.replace("ymxs," + SHAPES + ",1", "ymxs,18,1"),
                        "version 18, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15,"
                                + " 16 or 17"),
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
     * Up to version 6 a CSV file has no {@code mapping} column, so it is
     * skipped. A {@code transformation} or an {@code entry} block is an
     * unknown block there, reported as tools 0.6.0 do, before its cells and
     * before the timer blocks (csv.md 3.10, 4.1 step 5). A remap without
     * these blocks is a shape outside 0 to 2.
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
     * A source value that is not a whole number is an error of the form: in
     * JSON a single value and one of a row of two (json.md 8.1), in CSV a
     * text, an empty cell and a number outside 32 bits (csv.md 1.7, 5.2).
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

    /** The last version with a {@code shape} column for each timer (json.md
     *  2.4). */
    private static final int SHAPES = 12;

    /** The columns of a timer in versions 3 to 12, in the order of version
     *  12. */
    private static final List<String> SHAPED = List.of("shape", "target", "source",
            "prescaler", "count", "timerReset", "placeReset", "deferred", "mapping", "first",
            "last");

    /**
     * Converts a row of a timer from version 13 to the cells of
     * {@link #SHAPED}. {@code cells} has the cells by the name of their
     * column, and {@code none} is an empty cell. The shape is 2 for a stop, 0
     * for a start, 1 for a retune, 3 for a remap and 4 for a recut. A flag is
     * 1 or 0, and a cell that the shape does not use is empty. In a tune that
     * came from version 12 each change is only one of these.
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
     *  {@link #SHAPED}. {@code leave} is the columns that a test leaves out
     *  (json.md 2.4). */
    private static boolean has(String named, int version, String... leave) {
        return !List.of(leave).contains(named)
                && (version >= 8 || !named.equals("first") && !named.equals("last"))
                && (version >= 7 || !named.equals("mapping"))
                && (version >= 5 || !named.equals("deferred"));
    }

    /** The JSON file with every cell of a column written out, without runs
     *  (json.md 1.9). */
    private static String cells(String json) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        ObjectNode tree = (ObjectNode) mapper.readTree(json);
        expand(tree);
        return mapper.writeValueAsString(tree);
    }

    /** Does so for the tree of such a file. */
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

    /** Converts a JSON file from the current version to {@code version},
     *  which has shapes and no runs. The columns {@code leave} are left out.
     */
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

    /** Writes out every cell of the columns in an object, and in the objects
     *  within it. A run is an element -n below -1, for n cells of -1 (json.md
     *  1.9). */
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

    /** The parts for the registers of a target, in its order. {@code parts}
     *  has them by the name of the register, and a register that is not in it
     *  has 0. */
    private static List<String> parts(Map<String, Integer> parts, int target) {
        List<String> out = new ArrayList<>();
        for (org.ymxs.YMXS.Register register : org.ymxs.Tunes.registers(
                org.ymxs.Tunes.target(target))) {
            out.add(String.valueOf(parts.getOrDefault(Json.name(register), 0)));
        }
        return out;
    }

    /** A mapping up to version 12: 0 where every part is 0, and otherwise the
     *  parts with {@code between} between them, in an array for JSON. */
    private static String mapping(List<String> parts, String between) {
        if (parts.stream().allMatch(part -> part.equals("0"))) {
            return "0";
        }
        String joined = String.join(between, parts);
        return between.equals(",") ? "[" + joined + "]" : joined;
    }

    /** Converts a CSV file from the current version to {@code version}, which
     *  has shapes. The columns {@code leave} are left out. The parts of a
     *  mapping are in the order of the target that the row starts, or of the
     *  first start on its timer. */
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
            } else if (said.startsWith("ymxs," + Json.ONE_COLUMN + ",")) {
                said = "ymxs," + version + said.substring(("ymxs," + Json.ONE_COLUMN).length());
            }
            out.append(said).append('\n');
        }
        return out.substring(0, out.length() - 1);
    }

    /** Runs {@code wrong} with both tools, and checks the exit code 1 and the
     *  line. */
    private static void wrongInBothTrees(Wrong wrong) throws Exception {
        wrongInBothTrees(wrong.tool(), wrong.in().getBytes(), 1, wrong.line());
    }

    /** Runs a call that is an error with both tools, and checks the exit
     *  code, the line and the empty output. */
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

    /** An LHA archive of level 0 with {@code dump} in it, not compressed. Its
     *  header has {@code unpacked} as the size (ym.md 2.5). */
    private static byte[] stored(byte[] dump, int unpacked) {
        java.io.ByteArrayOutputStream header = new java.io.ByteArrayOutputStream();
        header.writeBytes("-lh0-".getBytes(StandardCharsets.US_ASCII));
        for (int size : new int[] {dump.length, unpacked}) {
            for (int at = 0; at < 4; at++) {
                header.write(size >> (8 * at));
            }
        }
        // the time, the attribute, level 0, and the length of the name
        header.writeBytes(new byte[] {0, 0, 0, 0, 0x20, 0, 4});
        header.writeBytes("a.ym".getBytes(StandardCharsets.US_ASCII));
        int crc = 0;
        for (byte one : dump) {
            crc ^= one & 0xFF;
            for (int bit = 0; bit < 8; bit++) {
                crc = crc >> 1 ^ (crc & 1) * 0xA001;
            }
        }
        header.write(crc);
        header.write(crc >> 8);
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
     * Four inputs that once ended a tool with an exception or a panic: a
     * writer with a line feed (tools.md 7.4), text after the JSON for
     * ymxs-merge (8.5), an archive that is shorter than its size field (ym.md
     * 2.5, 3.1), and a ROW below 0 (9.3).
     */
    @Test
    void anInputThatCrashedEndsWithALineInBothTrees() throws Exception {
        String json = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        String writer = "\"writer\": \"by hand\"";
        assertTrue(json.contains(writer), "the example has a writer");
        wrongInBothTrees(new Wrong("ymxs-json-to-csv",
                json.replace(writer, "\"writer\": \"by\\nhand\""), UNWRITABLE + "by\\nhand"));

        // the two trees have different parsers, so only the beginning of the
        // line is the same
        byte[] trailing = (json + "xyz").getBytes(StandardCharsets.UTF_8);
        for (Ran one : List.of(ran(Path.of("bin"), "ymxs-merge", trailing),
                ran(built(), "ymxs-merge", trailing))) {
            assertEquals(1, one.exit(), one.said());
            assertEquals(0, one.out().length, "ymxs-merge leaves standard output empty");
            assertTrue(one.said().startsWith("ymxs-merge: this is not JSON: "), one.said());
        }

        // 1,000 arrays in the root object are 1,001 levels (json.md 1.3)
        both("ymxs-check", noted(json, 999));
        for (Ran one : List.of(ran(Path.of("bin"), "ymxs-check", noted(json, 1000)),
                ran(built(), "ymxs-check", noted(json, 1000)))) {
            assertEquals(1, one.exit(), one.said());
            assertEquals(0, one.out().length, "ymxs-check leaves standard output empty");
            assertTrue(one.said().startsWith("ymxs-check: this is not JSON: "), one.said());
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

    /** The tune with a key {@code note}, which readers skip (json.md 2.2),
     *  whose value is {@code arrays} arrays, each in the one before. */
    private static byte[] noted(String json, int arrays) {
        return ("{\"note\": " + "[".repeat(arrays) + "]".repeat(arrays) + ","
                + json.substring(1)).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * ymxs-merge reads each multi of a stream by itself. An array at the root
     * is an error (json.md 8.2), also with a multi after it, and a byte order
     * mark can start each multi (tools.md 8.1).
     */
    @Test
    void eachMultiOfAStreamIsReadByItselfInBothTrees() throws Exception {
        String json = Files.readString(Path.of("doc/tunes/example.json"));
        String circus = Files.readString(Path.of("doc/tunes/circus.json"));
        String line = "format is null, and this form requires a text";
        wrongInBothTrees(new Wrong("ymxs-merge", "[" + json + "]", line));
        wrongInBothTrees(new Wrong("ymxs-merge", "[" + json + "]" + circus, line));
        byte[] plain = both("ymxs-merge", (circus + json).getBytes(StandardCharsets.UTF_8));
        for (String between : List.of("\uFEFF", "\n\uFEFF", "\uFEFF\n")) {
            assertArrayEquals(plain, both("ymxs-merge", (circus.strip() + between + json)
                    .getBytes(StandardCharsets.UTF_8)));
        }
        wrongInBothTrees(new Wrong("ymxs-check", "{\"format\": \"one\\ntwo\"}",
                "a tree of one\\ntwo, and this reads ymxs"));
    }

    /** A tune of six rows in version 15 that has a run in every kind of
     *  column: a register, a sync length, and each column of a timer and of
     *  its mapping. It is TextTest.RUNS. */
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
     * Runs of -1 (json.md 1.9). The tune with runs and the tune with every
     * cell written out have the same output, in JSON and CSV. The errors are
     * a run past the last row, an element that is not a whole number, and a
     * value below -1 in a column of syncs or in a file of version 12.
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
     * A row count below 1 (json.md 7.1 step 5, csv.md 4.1 step 4). A tune
     * with a cell then has an error of the form, with the count as it is
     * there. A tune without one has the error of an empty table (SPEC.md
     * 1.11).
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

    /** A tune has 1 to 1,048,576 rows (SPEC.md 1.4). A larger count is
     *  reported before the rows are built (json.md 7.1, csv.md 4.1). */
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

    /** Input that is not UTF-8 is an error, with the line and the first wrong
     *  byte (json.md 8.1, csv.md 5.1). The cases are a title in ISO 8859-1,
     *  an encoded surrogate, a character that ends early, and a file in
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

    /** The file with {@code bytes} inserted after its first {@code lines}
     *  lines. */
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

    /** A YM6! dump with two silent frames, and this name and author, with one
     *  byte for each character (ym.md 2.3). */
    private static byte[] ym6(String name, String author) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        out.writeBytes("YM6!LeOnArD!".getBytes(StandardCharsets.US_ASCII));
        // 2 frames, no attributes, no samples, a clock of 2,000,000, 50 Hz,
        // loop frame 0 and no extra data; the high byte of a number comes
        // first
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
     * Inputs that the Go tools once read differently from the documents: the
     * order in which the columns of a JSON start are read (json.md 7.1 step
     * 8), a file, tune or source that is not an object (json.md 8.2), the
     * {@code repeat} of a CSV source (csv.md 4.1 step 5), the text of a cell
     * or a block name in a message (csv.md 5.1), a character that counts as
     * two (tools.md 1.7), and the name, author and first bytes of a dump
     * (tools.md 9.4, ym.md 3).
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

    /** A file that begins with a byte order mark has the same output as the
     *  file without it (json.md 1.3, csv.md 1.2). ymxs-check copies the mark,
     *  as it does the rest of the text. */
    @Test
    void aByteOrderMarkIsSkippedInBothTrees() throws Exception {
        byte[] json = file("doc/tunes/example.json");
        byte[] csv = file("doc/tunes/example.csv");
        assertArrayEquals(both("ymxs-json-to-csv", json), both("ymxs-json-to-csv", marked(json)));
        assertArrayEquals(both("ymxs-csv-to-json", csv), both("ymxs-csv-to-json", marked(csv)));
        assertArrayEquals(both("ymxs-merge", json), both("ymxs-merge", marked(json)));
        assertArrayEquals(marked(json), both("ymxs-check", marked(json)));
    }

    /** A CSV file as a spreadsheet saves it (csv.md 1.2 to 2.1). It has a
     *  source without a name that plays once, so that its row has only
     *  commas. The output is the same as for the file before it was saved.
     *  The errors are a heading of only commas, a line before the first
     *  heading, and semicolons in place of the commas (2.3), also after the
     *  first heading. */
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
        String semicolons = csv.replace(',', ';');
        for (String one : List.of(semicolons, semicolons.replaceFirst("\n", ";;;;\r\n"))) {
            wrongInBothTrees(new Wrong("ymxs-csv-to-json", one,
                    "the separator is \";\", and this reads \",\""));
        }
    }

    /** A tune of eight rows with both scales, three detunes and an effect on
     *  each pitch target. It is TextTest.SIXTEEN. */
    private static final String SIXTEEN = """
            {"format":"ymxs","version":16,"tunes":[{"title":"pitches","composer":"",
            "writer":"t","rate":50,"rows":8,"repeat":0,
            "sources":[{"name":"triangle","repeat":0,"values":[0,1,2,1]},
            {"name":"buzzer","repeat":0,"values":[[0,8],[1,8],[2,8]]}],
            "transformations":[],
            "toneScale":{"period":268369920,"octave":512},
            "buzzerScale":{"period":2147483647,"octave":16384},
            "detunes":[{"name":"flat","entries":[0,0,0]},
            {"name":"down, up","entries":[-12,0,12]},
            {"name":"","entries":[-16383,-1,0]}],
            "registers":{"r7":[56,-7]},
            "timerA":{"source":[1,-7],"target":[31,-7],"prescaler":[4,-7],
            "count":[100,-2,90,-4],"timerReset":[1,-7],"placeReset":[1,-3,1,-3],
            "first":[-5,1,-2],"last":[-5,3,-2],"note":[700,-2,712,-1,16383,-2],
            "detune":[1,-3,2,3,-2],"stop":[-7,1]},
            "timerB":{"source":[-1,1,-2,1,1,1,-1],"target":[-1,32,-6],
            "prescaler":[-1,10,-6],"count":[-1,0,-6],"placeReset":[-2,1,-5],
            "note":[-1,0,-2,24,-3],"detune":[-1,1,-3,2,-2]},
            "timerC":{"source":[-2,1,-5],"target":[-2,33,-5],
            "prescaler":[-2,200,-5],"count":[255,-7],"timerReset":[-4,1,-3],
            "placeReset":[-4,1,-3],"first":[-4,1,-3],"last":[-4,3,-3],
            "note":[900,-3,901,-3],"detune":[-2,2,-5]},
            "timerD":{"source":[2,-7],"target":[34,-7],"prescaler":[50,-7],
            "count":[60,-2,61,-4],"timerReset":[1,-7],"placeReset":[1,-7],
            "note":[5000,-2,5100,-4],"detune":[2,-7],"stop":[-7,1]}}]}""";

    /**
     * Scales, detunes and pitch targets, in version 16 (json.md 3.9, 3.10,
     * csv.md 3.13 to 3.15). The tune goes through both forms and is the same
     * text again. Merged with a tune without pitches, it makes the multi one
     * of version 16 (json.md 2.1).
     */
    @Test
    void aPitchReadsTheSameInBothTrees() throws Exception {
        byte[] tune = SIXTEEN.getBytes(StandardCharsets.UTF_8);
        byte[] json = both("ymxs-merge", tune);
        assertEquals(SIXTEEN.replaceAll("\\s+", ""),
                new String(json, StandardCharsets.UTF_8).replaceAll("\\s+", ""));
        assertArrayEquals(tune, both("ymxs-check", tune), "the check writes its input");
        byte[] csv = both("ymxs-json-to-csv", json);
        assertArrayEquals(json, both("ymxs-csv-to-json", csv), "the tables read back");
        for (String each : List.of("ymxs,16,1\n", "tone,268369920,512\nbuzzer,2147483647,",
                "### detune\nname\n\"\"\n\n### step\nlevel,step\n0,-16383\n1,-1\n2,0\n",
                "0,2,34,50,60,1,1,,,,,5000,2,\n")) {
            assertTrue(new String(csv, StandardCharsets.UTF_8).contains(each), each);
        }
        String example = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        String merged = new String(both("ymxs-merge", (example + SIXTEEN).getBytes(
                StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        assertTrue(example.contains("\"version\": 15,") && merged.contains("\"version\": 16,"),
                merged);
        assertEquals(example, new String(both("ymxs-merge", example.replace(
                "\"version\": 15,", "\"version\": 16,").getBytes(StandardCharsets.UTF_8)),
                StandardCharsets.UTF_8), "a file of version 16 without pitches");
    }

    /** Each error of the form of version 16, in JSON and in CSV, and the
     *  same keys, columns, blocks and targets in version 15 (json.md 2.4,
     *  8.1, csv.md 3.10, 5.1). */
    @Test
    void eachErrorOfTheFormOfAPitchIsOneLineInBothTrees() throws Exception {
        String csv = new String(both("ymxs-json-to-csv",
                SIXTEEN.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        String tone = "{\"period\":268369920,\"octave\":512}";
        String notes = "\"note\":[5000,-2,5100,-4]";
        String end = "\"detune\":[2,-7],\"stop\":[-7,1]";
        String pair = ", and this form requires a period and an octave";
        String whole = ", and this form requires a whole number";
        String array = ", and this form requires an array";
        String field = ", and a stop sets no field";
        String absent = "\" table, which this form does not have";
        String tones = "tone,268369920,512\n";
        String buzzers = "buzzer,2147483647,16384\n";
        String flat = "### detune\nname\nflat\n";
        String row = ",5000,2,\n";
        String stop = "7,,,,,,,,,,,,,1\n";
        String fifteen = "\"version\":15";
        List<Wrong> wrong = new ArrayList<>();
        for (String[] one : new String[][] {
            {tone, "null", "toneScale is null" + pair},
            {"{\"period\":2147483647,\"octave\":16384}", "[1, 2]",
                "buzzerScale is an array" + pair},
            {tone, "{\"octave\":512}", "period is null" + whole},
            {"\"octave\":512", "\"octave\":1.50", "octave is 1.50" + whole},
            {"\"detunes\":[", "\"detunes\":{\"a\": 1},\"x\":[",
                "detunes is {\"a\":1}" + array},
            {"{\"name\":\"flat\",\"entries\":[0,0,0]}", "7", "entries is null" + array},
            {"\"flat\"", "null", "name is null, and this form requires a text"},
            {"[-12,0,12]", "[-12,0,\"x\"]", "down, up at entry 2 is \"x\"" + whole},
            {notes, "\"note\":5000", "Timer D's note is 5000, and this form requires a column"},
            {notes, "\"note\":[5000,-6]", "Timer D's note is 7 values long, and the tune has 8"
                + " rows"},
            {end, "\"detune\":[2,-6,null],\"stop\":[-7,1]",
                "Timer D's detune at row 7 is null" + whole},
            {notes, "\"note\":[5000,-6,1]", "row 7 stops Timer D and sets note" + field},
            {end, "\"detune\":[2,-6,1],\"stop\":[-7,1]",
                "row 7 stops Timer D and sets detune" + field},
            {"[31,-7]", "[35,-7]", "no target 35: a tune reaches 0 to 34"},
            {"\"version\":16", fifteen, "timerA note, and version 15 has no notes"},
        }) {
            assertTrue(SIXTEEN.contains(one[0]), "the tune has " + one[0]);
            wrong.add(new Wrong("ymxs-check", SIXTEEN.replace(one[0], one[1]), one[2]));
        }
        // a reader skips the keys x and y (json.md 2.2)
        String without = SIXTEEN.replace("\"version\":16", fifteen)
                .replace("\"note\"", "\"x\"");
        wrong.add(new Wrong("ymxs-check", without, "timerA detune, and version 15 has no"
                + " detunes"));
        wrong.add(new Wrong("ymxs-check", without.replace("\"detune\"", "\"y\""),
                "target 31, and version 15 reaches 0 to 30"));
        for (String[] one : new String[][] {
            {tones, "noise,1,512\n", "target is \"noise\", and this form requires tone or"
                + " buzzer"},
            {buzzers, "tone,1,512\n", "tune 1 sets the tone scale twice"},
            {tones, "tone,,512\n", "period is \"\"" + whole},
            {tones, "tone,1,1 2\n", "octave is \"1 2\"" + whole},
            {flat, "### detune\nname\n", "tune 1 opens a detune with 0 rows, and one row opens it"},
            {flat, "", "tune 1 opens steps before any detune"},
            {"0,-12\n", "0,x\n", "step is \"x\"" + whole},
            {row, ",5.0,2,\n", "note is \"5.0\"" + whole},
            {row, ",5000,\u0662,\n", "detune is \"\u0662\"" + whole},
            {stop, "7,,,,,,,,,,,1,,1\n", "row 7 stops Timer A and sets note" + field},
            {"0,1,31,4,", "0,1,-1,4,", "no target -1: a tune reaches 0 to 34"},
            {"ymxs,16,1", "ymxs,15,1", "tune 1 opens a \"### scale" + absent},
        }) {
            assertTrue(csv.contains(one[0]), "the tables have " + one[0]);
            wrong.add(new Wrong("ymxs-csv-to-json", csv.replace(one[0], one[1]), one[2]));
        }
        String scale = "### scale\ntarget,period,octave\n" + tones + buzzers + "\n";
        String tables = csv.replace("ymxs,16,1", "ymxs,15,1").replace(scale, "");
        wrong.add(new Wrong("ymxs-csv-to-json", tables, "tune 1 opens a \"### detune"
                + absent));
        wrong.add(new Wrong("ymxs-csv-to-json", tables.replaceAll("### detune\n.*\n.*\n\n",
                ""), "tune 1 opens a \"### step" + absent));
        for (Wrong each : wrong) {
            wrongInBothTrees(each);
        }
        for (String[] one : new String[][] {
            {"note,detune,stop\n", "timerA note, and version 15 has no notes"},
            {"x,detune,stop\n", "timerA detune, and version 15 has no detunes"},
            {"x,y,stop\n", "target 31, and version 15 reaches 0 to 30"},
        }) {
            wrongInBothTrees(new Wrong("ymxs-csv-to-json", tables.replaceAll(
                    "### (detune|step)\n(.+\n)+\n", "").replace("note,detune,stop\n", one[0]),
                    one[1]));
        }
        byte[] skipped = ("{\"format\":\"ymxs\"," + fifteen + ",\"tunes\":[{\"title\":\"\","
                + "\"composer\":\"\",\"writer\":\"t\",\"rate\":50,\"rows\":1,\"sources\":[],"
                + "\"transformations\":[],\"toneScale\":7,\"buzzerScale\":null,"
                + "\"detunes\":{}}]}").getBytes(StandardCharsets.UTF_8);
        assertTrue(new String(both("ymxs-merge", skipped), StandardCharsets.UTF_8)
                .contains("\"version\": 15,"), "version 15 skips the three keys");
    }

    /**
     * Each error of a scale, a detune, and a start or a change on a pitch
     * target (SPEC.md 1.11). The errors of a start are on Timer D, the only
     * one with its source. In the last two cases a change is wrong for a start
     * before it, once in the first pass and once in the loop alone.
     */
    @Test
    void eachErrorOfTheStructureOfAPitchIsOneLineInBothTrees() throws Exception {
        String at0 = "row 0: Timer D: ";
        String on = at0 + "a source on pitchBuzzer whose row 1 is ";
        String rows = "[[0,8],[1,8],[2,8]]";
        String notes = "\"note\":[5000,-2,5100,-4]";
        String detune = "\"detune\":[2,-7]";
        String timer = "{\"source\":[2,-7],";
        String outside = " of the scale, and a scale has entries 0 to 16383";
        for (String[] one : new String[][] {
            {"268369920", "268402688", "tone scale: a period of 268402688 for entry 0: a tone"
                + " scale has 1 to 268402687, which is 65536 times the period"},
            {"2147483647", "0", "buzzer scale: a period of 0 for entry 0: a buzzer scale has 1"
                + " to 2147483647, which is 65536 times the period"},
            {"\"octave\":512", "\"octave\":500", "tone scale: an octave of 500 entries: it has"
                + " 128, 256, 512, 1024, 2048, 4096, 8192 or 16384"},
            {"[0,0,0]", "[]", "detune 1, flat: the detune has 0 entries, and a detune has 1 to"
                + " 16"},
            {notes, "\"note\":[-3,5100,-4]", at0 + "a start of no note, and this timer keeps"
                + " none"},
            {detune, "\"detune\":[-8]", at0 + "a start of no detune, and this timer keeps"
                + " none"},
            {"\"buzzerScale\":{\"period\":2147483647,\"octave\":16384},", "",
                at0 + "a start on pitchBuzzer, and the tune has no buzzer scale"},
            {timer, "{\"source\":[0,-7],", at0 + "copy from frame on pitchBuzzer, which reads"
                + " levels and not the values of a frame"},
            {notes, "\"note\":[5000,-2,16384,-4]", "row 3: Timer D: a note of 16384: a note is"
                + " an entry of a scale, 0 to 16383"},
            {detune, "\"detune\":[4,-7]", at0 + "a detune of 4, and the tune has 3"},
            {rows, "[[0,8],[-1,8],[2,8]]", at0 + "row 1 is -1, and a register is 0 upward"},
            {rows, "[[0,8],[16,8],[2,8]]", on + "16, and a level is 0 to 15"},
            {rows, "[[0,8],[1,16],[2,8]]", on + "16, and the target is 0 to 15"},
            {rows, "[[0,8],[3,8],[2,8]]", on + "3, and the detune has levels 0 to 2"},
            {"[-12,0,12]", "[-12,0,12000]", at0 + "level 2 of the source is entry 17000"
                + outside + "\ntune 1: row 3: Timer D: start of row 0: level 2 of the source is"
                + " entry 17100" + outside},
            {"[-16383,-1,0]", "[-16383,-1]", "row 5: Timer A: start of row 0: a source on"
                + " pitchToneA whose row 2 is 2, and the detune has levels 0 to 1"},
            {"\"note\":[900,-3,901,-3]", "\"note\":[5,-1,900,-1,901,-3]", "row 0, after the wrap:"
                + " Timer C: start of row 2: level 0 of the source is entry -7" + outside},
        }) {
            assertTrue(SIXTEEN.contains(one[0]), "the tune has " + one[0]);
            wrongInBothTrees(new Wrong("ymxs-check", SIXTEEN.replace(one[0], one[1]),
                    "tune 1: " + one[2]));
        }
    }

    /** A tune of six rows with a level part and a shape part on Timers A and
     *  D. It is TextTest.SEVENTEEN. */
    private static final String SEVENTEEN = """
            {"format":"ymxs","version":17,"tunes":[{"title":"parts","composer":"",
            "writer":"t","rate":50,"rows":6,"repeat":0,
            "sources":[{"name":"triangle","repeat":0,"values":[0,1,2,1]},
            {"name":"buzzer","repeat":0,"values":[[0,0],[1,1],[2,0]]}],
            "transformations":[{"name":"half","entries":[0,0,1]},
            {"name":"shapes","entries":[8,10]}],
            "toneScale":{"period":268369920,"octave":512},
            "buzzerScale":{"period":2147483647,"octave":16384},
            "detunes":[{"name":"two","entries":[0,12]},
            {"name":"three","entries":[-1,0,1]}],
            "registers":{"r7":[56,-5]},
            "timerA":{"source":[1,-5],"target":[31,-5],"prescaler":[50,-5],
            "count":[60,-5],"timerReset":[1,-5],"placeReset":[1,-5],
            "mapping":{"r8":[-1,2,-4],"level":[1,1,0,-3],"shape":[-1,2,-2,0,-1]},
            "note":[700,-5],"detune":[1,-1,2,-3],"stop":[-5,1]},
            "timerD":{"source":[2,-5],"target":[34,-5],"prescaler":[50,-5],
            "count":[61,-5],"timerReset":[1,-5],"placeReset":[1,-5],
            "mapping":{"level":[-1,1,-4],"shape":[2,-5]},
            "note":[5000,-5],"detune":[2,-5],"stop":[-5,1]}}]}""";

    /**
     * A level part and a shape part, in version 17 (json.md 6.7, csv.md
     * 3.10). The tune and pitch-mapping.json of the kit go through both forms
     * and are the same text again. Merged with tunes of versions 15 and 16,
     * the tune makes the multi one of version 17. A file of version 17
     * without the two parts is written in version 15 or 16 (json.md 2.1), and
     * version 16 of JSON skips the two columns (2.4).
     */
    @Test
    void aLevelPartAndAShapePartReadTheSameInBothTrees() throws Exception {
        byte[] tune = SEVENTEEN.getBytes(StandardCharsets.UTF_8);
        byte[] json = both("ymxs-merge", tune);
        assertEquals(SEVENTEEN.replaceAll("\\s+", ""),
                new String(json, StandardCharsets.UTF_8).replaceAll("\\s+", ""));
        assertArrayEquals(tune, both("ymxs-check", tune), "the check writes its input");
        byte[] csv = both("ymxs-json-to-csv", json);
        assertArrayEquals(json, both("ymxs-csv-to-json", csv), "the tables read back");
        for (String each : List.of("ymxs,17,1\n", "0,1,31,50,60,1,1,,level:1,,,700,1,\n",
                "1,,,,,,,,r8:2 level:1 shape:2,,,,,\n", "4,,,,,,,,shape:0,,,,,\n")) {
            assertTrue(new String(csv, StandardCharsets.UTF_8).contains(each), each);
        }
        byte[] kit = file("doc/conformance/tunes/pitch-mapping.json");
        assertArrayEquals(kit, both("ymxs-csv-to-json", both("ymxs-json-to-csv", kit)));
        both("ymxs-check", kit);
        String example = new String(file("doc/tunes/example.json"), StandardCharsets.UTF_8);
        assertTrue(new String(both("ymxs-merge", (example + SIXTEEN + SEVENTEEN).getBytes(
                StandardCharsets.UTF_8)), StandardCharsets.UTF_8).contains("\"version\": 17,"));
        byte[] sixteen = both("ymxs-merge", SIXTEEN.getBytes(StandardCharsets.UTF_8));
        String skipped = "\"timerA\":{\"mapping\":{\"level\":7,\"shape\":[1]},";
        for (String one : List.of(SIXTEEN.replace("\"version\":16", "\"version\":17"),
                SIXTEEN.replace("\"timerA\":{", skipped))) {
            assertArrayEquals(sixteen, both("ymxs-merge", one.getBytes(StandardCharsets.UTF_8)),
                    one);
        }
    }

    /** Each error of the form of a level part or a shape part, in JSON and in
     *  CSV (json.md 8.1, csv.md 5.1). The last case is version 16 of CSV,
     *  which has neither pair. */
    @Test
    void eachErrorOfTheFormOfALevelPartIsOneLineInBothTrees() throws Exception {
        String csv = new String(both("ymxs-json-to-csv",
                SEVENTEEN.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
        String level = "\"level\":[1,1,0,-3]";
        String shape = "\"shape\":[-1,2,-2,0,-1]";
        String named = "Timer A's mapping ";
        String stop = "row 5 stops Timer A and sets mapping, and a stop sets no field";
        List<Wrong> wrong = new ArrayList<>();
        for (String[] one : new String[][] {
            {level, "\"level\":1", named + "level is 1, and this form requires a column"},
            {shape, "\"shape\":[2,-4]", named + "shape is 5 values long, and the tune has 6"
                + " rows"},
            {level, "\"level\":[1,-4,null]", named + "level at row 5 is null, and this form"
                + " requires a whole number"},
            {shape, "\"shape\":[-1,2,-2,0,0]", stop},
        }) {
            assertTrue(SEVENTEEN.contains(one[0]), "the tune has " + one[0]);
            wrong.add(new Wrong("ymxs-check", SEVENTEEN.replace(one[0], one[1]), one[2]));
        }
        String pairs = "\", and this form requires pairs rN:k, level:k or shape:k";
        String mapped = "r8:2 level:1 shape:2";
        for (String[] one : new String[][] {
            {mapped, "levels:1", "mapping is \"levels:1" + pairs},
            {mapped, "shape:x", "mapping is \"shape:x" + pairs},
            {mapped, mapped + " level:1", "mapping is \"" + mapped + " level:1\", and it sets"
                + " level twice"},
            {"5,,,,,,,,,,,,,1\n\n", "5,,,,,,,,level:0,,,,,1\n\n", stop},
            {"ymxs,17,1", "ymxs,16,1", "mapping is \"level:1\", and this form requires pairs"
                + " rN:k"},
        }) {
            assertTrue(csv.contains(one[0]), "the tables have " + one[0]);
            wrong.add(new Wrong("ymxs-csv-to-json", csv.replace(one[0], one[1]), one[2]));
        }
        for (Wrong each : wrong) {
            wrongInBothTrees(each);
        }
    }

    /**
     * Each error of a level part and of a shape part at a start, and at a
     * change of the part while the effect runs (SPEC.md 1.11). Row 1 of the
     * tune sets the level part of row 0 again, so two of the errors have a
     * second line. In the last case an idle timer keeps the part, and only the
     * start after the wrap is wrong. Each case is a list of texts and their
     * replacements, and then the lines.
     */
    @Test
    void eachErrorOfALevelPartOrAShapePartIsOneLineInBothTrees() throws Exception {
        String level = "\"level\":[1,1,0,-3]";
        String half = "\"entries\":[0,0,1]";
        String shapes = "\"entries\":[8,10]";
        String buzzer = "[[0,0],[1,1],[2,0]]";
        String shape = "\"shape\":[2,-5]";
        String a = "row 0: Timer A: ";
        String d = "row 0: Timer D: ";
        String key = "a source on pitchToneA whose row 2 is 2, and a key is 0 to 1";
        String of = "a source on pitchToneA whose row 2 is 2, and the detune has levels 0 to 1";
        String maps = "value 0 of row %d maps to %d on pitchToneA, and the detune has levels 0"
                + " to ";
        String again = "row 1: Timer A: start of row 0: ";
        String below = "level 2 of the source is entry -1 of the scale, and a scale has entries 0"
                + " to 16383";
        String wrap = "row 0, after the wrap: Timer A: ";
        for (String[] one : new String[][] {
            {level, "\"level\":[0,1,0,-3]", a + of},
            {level, "\"level\":[2,1,0,-3]", a + key, a + maps.formatted(0, 8) + 1,
                a + maps.formatted(1, 10) + 1, a + maps.formatted(3, 10) + 1},
            {half, "\"entries\":[0,0,2]", a + maps.formatted(2, 2) + 1,
                again + maps.formatted(2, 2) + 1},
            {"\"entries\":[0,12]", "\"entries\":[0,-701]", a + below, again + below},
            {buzzer, "[[0,0],[1,3],[2,0]]", d + "a source on pitchBuzzer whose row 1 is 3, and"
                + " a key is 0 to 1"},
            {shapes, "\"entries\":[8,16]", d + "value 1 of row 1 maps to 16 on pitchBuzzer,"
                + " and the target is 0 to 15"},
            {level, "\"level\":[3,1,0,-3]", a + "a mapping through transformation 3, and the"
                + " tune has 2"},
            {"\"detune\":[1,-1,2,-3]", "\"detune\":[1,-5]", "row 2: Timer A: start of row 0: "
                + of},
            {buzzer, "[[0,0],[1,3],[2,0]]", shape, "\"shape\":[-1,2,-4]",
                "row 1: Timer D: start of row 0: a source on pitchBuzzer whose row 1 is 3, and"
                + " a key is 0 to 1"},
            {level, "\"level\":[-4,2,-1]", "\"detune\":[1,-1,2,-3]", "\"detune\":[2,-5]",
                "\"note\":[700,-5],\"detune\":[2,-5],\"stop\":[-5,1]",
                "\"note\":[700,-5],\"detune\":[2,-5],\"stop\":[-3,1,-2]",
                wrap + key, wrap + maps.formatted(0, 8) + 2, wrap + maps.formatted(1, 10) + 2,
                wrap + maps.formatted(3, 10) + 2},
        }) {
            String json = SEVENTEEN;
            int at = 0;
            for (; !one[at].startsWith("row "); at += 2) {
                assertTrue(json.contains(one[at]), "the tune has " + one[at]);
                json = json.replace(one[at], one[at + 1]);
            }
            wrongInBothTrees(new Wrong("ymxs-check", json, "tune 1: " + String.join("\ntune 1: ",
                    List.of(one).subList(at, one.length))));
        }
    }

    /** The file with a byte order mark before it. */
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
     * A text that is not JSON. The message ends with that of the parser,
     * which differs between the two trees, so only its beginning is compared
     * (json.md 8.1).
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

    /**
     * Text directly after a number, {@code true}, {@code false} or
     * {@code null} at the root is invalid JSON in Java only (tools.md 11.5).
     * With white space between them both trees read the value.
     */
    @Test
    void textDirectlyAfterAValueAtTheRootIsAnotherErrorInEachTree() throws Exception {
        String form = "format is null, and this form requires a text\n";
        for (String text : List.of("123abc", "nullabc", "true1", "false_")) {
            byte[] in = text.getBytes(StandardCharsets.UTF_8);
            Ran java = ran(Path.of("bin"), "ymxs-check", in);
            Ran go = ran(built(), "ymxs-check", in);
            assertEquals(List.of(1, 1), List.of(java.exit(), go.exit()), text);
            assertTrue(java.said().startsWith("ymxs-check: this is not JSON: "), java.said());
            assertEquals("ymxs-check: " + form, go.said(), text);
        }
        for (String text : List.of("12 abc", "null abc", "null-")) {
            wrongInBothTrees(new Wrong("ymxs-check", text, form.strip()));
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
