package org.ymxs.tool;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;
import org.ymxs.Csv;
import org.ymxs.Text;
import org.ymxs.Tunes;
import org.ymxs.YMXS.Multi;

/**
 * Runs the tools in a pipe, as a user does, and checks the output of the last
 * one.
 *
 * <p>The tools run from {@code target/classes}. The test is skipped where
 * they are not built, or where {@code bin/run} would build them again, since a
 * test should not start a build within the build. {@code bin/suite} makes the
 * files for it (tools.md 11.6).
 */
@EnabledIf("theToolsAreBuilt")
final class PipeTest {

    /** Whether the tools are built. */
    static boolean theToolsAreBuilt() {
        return Files.exists(Path.of("target/classes/org/ymxs/tool/Tool.class"))
                && Files.exists(Path.of("target/classpath.txt"))
                && Files.exists(Path.of("target/classes/.built"));
    }

    /** The directory for the files of the runs. It is deleted after the
     *  tests. */
    private static Path folder = Path.of("target");

    @BeforeAll
    static void useAFolder(@TempDir Path made) {
        folder = made;
    }

    /** The result of a pipe. */
    private record Ran(int exit, String out, String said) { }

    /** Runs the tools as a pipe, where the first one reads {@code in}. */
    private static Ran pipe(byte[] in, String... tools) throws IOException,
            InterruptedException {
        Path said = Files.createTempFile(folder, "said", ".txt");
        Path input = Files.createTempFile(folder, "in", ".bin");
        Path out = Files.createTempFile(folder, "out", ".bin");
        Files.write(input, in);
        List<ProcessBuilder> built = new ArrayList<>();
        for (String tool : tools) {
            List<String> whole = new ArrayList<>(List.of(tool.split(" ")));
            whole.set(0, "bin/" + whole.get(0));
            built.add(new ProcessBuilder(whole).redirectError(
                    ProcessBuilder.Redirect.appendTo(said.toFile())));
        }
        built.get(0).redirectInput(input.toFile());
        built.get(built.size() - 1).redirectOutput(out.toFile());
        int exit = 0;
        for (Process one : ProcessBuilder.startPipeline(built)) {
            int was = one.waitFor();
            if (was != 0) {
                exit = was;
            }
        }
        return new Ran(exit, Files.readString(out), Files.readString(said));
    }

    private static byte[] packed() throws IOException {
        return Files.readAllBytes(Path.of("src/test/resources/packed.ym"));
    }

    private static Multi circus() throws IOException {
        return Text.read(Files.readString(Path.of("doc/tunes/circus.json")));
    }

    @Test
    void aPackedDumpRunsAllTheWayToTheTableForm() throws Exception {
        Ran ran = pipe(packed(), "ym-to-ymxs", "ymxs-check", "ymxs-json-to-csv");
        assertEquals(0, ran.exit(), ran.said());
        assertTrue(ran.out().startsWith("### multi\nformat,"), ran.out());
        assertEquals(circus(), Csv.read(ran.out()),
                "what comes out of the pipe is the tune that went in");
    }

    @Test
    void theTwoFormsCrossBackOverAPipe() throws Exception {
        Ran ran = pipe(packed(), "ym-to-ymxs", "ymxs-json-to-csv", "ymxs-csv-to-json");
        assertEquals(0, ran.exit(), ran.said());
        assertEquals(circus(), Text.read(ran.out()));
    }

    @Test
    void checkPassesWhatItReadsThroughUntouched() throws Exception {
        Ran once = pipe(packed(), "ym-to-ymxs");
        Ran twice = pipe(packed(), "ym-to-ymxs", "ymxs-check");
        assertEquals(once.out(), twice.out(), "the same text, character for character");
        assertTrue(twice.said().contains("every rule of SPEC.md 6 is satisfied"),
                twice.said());
    }

    @Test
    void anErrorStopsThePipeAndLeavesStandardOutputEmpty() throws Exception {
        Ran ran = pipe("{\"format\":\"nope\"}".getBytes(StandardCharsets.UTF_8),
                "ymxs-check");
        assertEquals(1, ran.exit(), ran.said());
        assertEquals("", ran.out(), "standard output stays empty");
        assertTrue(ran.said().contains("a tree of nope"), ran.said());
    }

    @Test
    void aDumpThatIsNeitherStopsTheFirstTool() throws Exception {
        Ran ran = pipe("not a dump".getBytes(StandardCharsets.UTF_8), "ym-to-ymxs");
        assertEquals(1, ran.exit(), ran.said());
        assertEquals("", ran.out());
        assertTrue(ran.said().contains("not a YM3!, YM3b, YM5! or YM6! dump"), ran.said());
    }

    @Test
    void silentCutsWhatAToolSaysDownToWhatIsWrong() throws Exception {
        Ran ran = pipe(packed(), "ym-to-ymxs -silent", "ymxs-check -silent");
        assertEquals(0, ran.exit(), ran.said());
        assertEquals("", ran.said(), "no fault, so no word of one");
        assertTrue(!ran.out().isEmpty(), "and the tune still came out");
    }

    @Test
    void severalTunesMergeIntoOneMulti() throws Exception {
        Ran one = pipe(packed(), "ym-to-ymxs -silent");
        Ran ran = pipe((one.out() + one.out()).getBytes(StandardCharsets.UTF_8),
                "ymxs-merge");
        assertEquals(0, ran.exit(), ran.said());
        Multi multi = Text.read(ran.out());
        assertEquals(2, multi.tunes().size());
        assertEquals(Tunes.size(multi.tunes().get(0).table()),
                Tunes.size(multi.tunes().get(1).table()));
        assertTrue(ran.said().contains("2 files with 2 tunes"), ran.said());
    }

    @Test
    void aToolTakesNoNamesButItsFlags() throws Exception {
        Ran ran = pipe(packed(), "ymxs-check tune.json");
        assertEquals(2, ran.exit(), ran.said());
        assertTrue(ran.said().contains("standard input"), ran.said());
    }

    /** The file of tools.md 4.1: a tune of four rows that repeats to row 4,
     *  with a source of two rows that repeats to row 2. */
    private static final String TWO_FAULTS = "{\"format\":\"ymxs\",\"version\":4,"
            + "\"tunes\":[{\"title\":\"Four rows, one square\",\"composer\":\"\","
            + "\"writer\":\"by hand\",\"rate\":50,\"rows\":4,\"repeat\":4,"
            + "\"sources\":[{\"name\":\"square 13\",\"repeat\":2,\"values\":[13,0]}],"
            + "\"registers\":{\"r0\":[163,142,251,89]},"
            + "\"timerA\":{\"shape\":[0,-1,-1,-1],\"target\":[8,-1,-1,-1],"
            + "\"source\":[1,-1,-1,-1],\"prescaler\":[50,-1,-1,-1],"
            + "\"count\":[60,-1,-1,-1],\"timerReset\":[1,-1,-1,-1],"
            + "\"placeReset\":[1,-1,-1,-1]}}]}";

    /** The beginning of a line that a tool writes: the name of the tool, or
     *  the prefix of the second line where a tune has several errors. */
    private static final java.util.regex.Pattern OF_A_RUN =
            java.util.regex.Pattern.compile("^(ym-to-ymxs|ymxs-check|ymxs-json-to-csv"
                    + "|ymxs-csv-to-json|ymxs-merge|tune \\d+): ");

    /** The lines in the document that a tool writes, in a fenced block or
     *  indented by four spaces. A line with a placeholder, such as
     *  {@code <name>} or X, is left out. */
    private static List<String> quoted(String document) {
        List<String> lines = new ArrayList<>();
        boolean fenced = false;
        for (String line : document.split("\n")) {
            if (line.startsWith("```")) {
                fenced = !fenced;
                continue;
            }
            String said = fenced ? line : line.startsWith("    ")
                    ? line.substring(4) : "";
            if (said.isBlank() || said.contains("<") || said.contains("\"X\"")
                    || said.contains(" X ") || !OF_A_RUN.matcher(said).find()) {
                continue;
            }
            lines.add(said);
        }
        return lines;
    }

    /**
     * Runs the examples of tools.md and compares each line that the document
     * quotes. The figures in those lines change with the tunes, and this test
     * finds a document that was not updated.
     */
    @Test
    void everyLineTheDocumentQuotesIsALineARunWrites() throws Exception {
        StringBuilder said = new StringBuilder();
        for (String[] run : new String[][] {
            {"doc/tunes/two-tunes.json", "ymxs-check"},
            {"doc/conformance/tunes/one-row.json", "ymxs-check"},
            {"doc/tunes/warnings.json", "ymxs-check"},
            {"doc/tunes/example.json", "ymxs-json-to-csv"},
            {"doc/tunes/example.csv", "ymxs-csv-to-json"},
        }) {
            said.append(pipe(Files.readAllBytes(Path.of(run[0])), run[1]).said());
        }
        said.append(pipe(TWO_FAULTS.getBytes(StandardCharsets.UTF_8),
                "ymxs-check").said());
        said.append(pipe(packed(), "ym-to-ymxs").said());
        String twice = Files.readString(Path.of("doc/tunes/example.json"));
        said.append(pipe((twice + twice).getBytes(StandardCharsets.UTF_8),
                "ymxs-merge").said());

        List<String> lines = quoted(Files.readString(Path.of("doc/tools.md")));
        assertTrue(lines.size() >= 8, () -> "the document quotes " + lines.size()
                + " lines of a run; the check is asleep");
        List<String> missing = new ArrayList<>();
        for (String line : lines) {
            if (!said.toString().contains(line)) {
                missing.add(line);
            }
        }
        assertTrue(missing.isEmpty(), () -> "tools.md quotes a line no run"
                + " writes:\n" + String.join("\n", missing) + "\nthe runs wrote:\n"
                + said);
    }

    /** A JSON array of 256 zeros. */
    private static String silent() {
        return "[" + String.join(",", java.util.Collections.nCopies(256, "0")) + "]";
    }

    /** A source that no row starts and a transformation that no row uses are
     *  one message of two lines. The source is on the first line, which alone
     *  has the name of the tool (tools.md 4.1, 4.5). */
    @Test
    void anUnusedTransformationIsOneTextAfterTheUnstartedSources() throws Exception {
        String json = "{\"format\":\"ymxs\",\"version\":7,\"tunes\":[{\"title\":\"\","
                + "\"composer\":\"\",\"writer\":\"t\",\"rate\":50,\"rows\":1,\"repeat\":0,"
                + "\"sources\":[{\"name\":\"spare\",\"values\":[1]}],"
                + "\"transformations\":[{\"name\":\"quiet\",\"entries\":" + silent() + "}]}]}";
        Ran ran = pipe(json.getBytes(StandardCharsets.UTF_8), "ymxs-check");
        assertEquals(1, ran.exit(), ran.said());
        assertEquals("", ran.out(), "standard output stays empty");
        assertEquals("ymxs-check: source 1, spare, is started by no row, and a source a tune"
                + " does not run is dropped where this form is read\n"
                + "transformation 1, quiet, is used by no row, and a transformation a tune"
                + " does not map through is dropped where this form is read\n", ran.said());
    }

    /** A transformation whose name has a line feed is an error of
     *  ymxs-json-to-csv. The message has it as {@code \n}, and so is one line
     *  (tools.md 7.4). */
    @Test
    void aTransformationNameWithALineFeedStopsTheCsvEmitter() throws Exception {
        String json = "{\"format\":\"ymxs\",\"version\":7,\"tunes\":[{\"title\":\"\","
                + "\"composer\":\"\",\"writer\":\"t\",\"rate\":50,\"rows\":1,\"repeat\":0,"
                + "\"sources\":[{\"name\":\"low\",\"repeat\":0,\"values\":[0]}],"
                + "\"transformations\":[{\"name\":\"two\\nlines\",\"entries\":" + silent()
                + "}],\"timerA\":{\"shape\":[0],\"target\":[8],\"source\":[1],"
                + "\"prescaler\":[200],\"count\":[192],\"timerReset\":[1],\"placeReset\":[1],"
                + "\"deferred\":[0],\"mapping\":[[1]]}}]}";
        Ran ran = pipe(json.getBytes(StandardCharsets.UTF_8), "ymxs-json-to-csv");
        assertEquals(1, ran.exit(), ran.said());
        assertEquals("", ran.out(), "standard output stays empty");
        assertEquals("ymxs-json-to-csv: a value with a line feed or a carriage return in"
                + " it, which this form cannot write: two\\nlines\n", ran.said());
    }

    /** A closed pipe is a failed write: one line, and exit code 2 (tools.md
     *  3.5, 3.6). */
    @Test
    void aClosedPipeIsReported() throws Exception {
        closedPipe(folder, "bin/ymxs-check");
    }

    /** Runs ymxs-check, and closes its output after one byte. The output is
     *  larger than a pipe, so the tool is still in its write then. Its
     *  messages are in a file in {@code into}. */
    static void closedPipe(Path into, String... command) throws Exception {
        List<String> whole = new ArrayList<>(List.of(command));
        whole.add("-silent");
        Path said = Files.createTempFile(into, "said", ".txt");
        Process ran = new ProcessBuilder(whole)
                .redirectInput(Path.of("doc/tunes/hydrophobic.ymxs").toFile())
                .redirectError(said.toFile()).start();
        ran.getInputStream().read();
        ran.getInputStream().close();
        assertEquals(2, ran.waitFor(), Files.readString(said));
        assertEquals(List.of("ymxs-check: cannot write standard output"),
                Files.readAllLines(said).stream()
                        .filter(line -> !line.contains(": warning: ")).toList());
    }
}
