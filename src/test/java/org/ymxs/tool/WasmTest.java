package org.ymxs.tool;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Compares the tools in ymxs.wasm, run under Node, with the Go tools
 * (doc/tools.md 13.4). For the same call both must have the same output,
 * report and exit code. {@code src/test/js/ymxs.test.mjs} tests the library.
 *
 * <p>The test is skipped without go or node. bin/suite requires both.
 */
final class WasmTest {

    private static final List<String> TOOLS = List.of("ym-to-ymxs", "ymxs-check",
            "ymxs-csv-to-json", "ymxs-json-to-csv", "ymxs-merge");

    /** The directory of the Go tools, the scripts of wasm/ and the module,
     *  which are built once for all tests here. */
    private static Path built;

    @BeforeAll
    static void buildTheModule(@TempDir Path folder)
            throws IOException, InterruptedException {
        built = folder;
        Assumptions.assumeTrue(onThePath("go", "version"), "no go on the path");
        Assumptions.assumeTrue(onThePath("node", "--version"), "no node on the path");
        try (Stream<Path> scripts = Files.list(Path.of("wasm"))) {
            for (Path script : scripts.toList()) {
                Files.copy(script, built.resolve(script.getFileName().toString()));
            }
        }
        build(Map.of(), "-o", built + "/", "./cmd/...");
        build(Map.of("GOOS", "wasip1", "GOARCH", "wasm"), "-o",
                built.resolve("ymxs.wasm").toString(), "./wasm");
    }

    private static boolean onThePath(String tool, String flag) {
        try {
            return new ProcessBuilder(tool, flag).redirectErrorStream(true)
                    .start().waitFor() == 0;
        } catch (IOException | InterruptedException no) {
            return false;
        }
    }

    private static void build(Map<String, String> environment, String... arguments)
            throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("go", "build"));
        command.addAll(List.of(arguments));
        ProcessBuilder go = new ProcessBuilder(command).directory(Path.of("go").toFile())
                .redirectErrorStream(true);
        go.environment().putAll(environment);
        Process ran = go.start();
        String said = new String(ran.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, ran.waitFor(), String.join(" ", command) + ": " + said);
    }

    /** The result of one run. */
    private record Ran(int exit, byte[] out, String said) { }

    private static Ran ran(byte[] in, List<String> command)
            throws IOException, InterruptedException {
        Path input = Files.createTempFile(built, "in", ".bin");
        Path said = Files.createTempFile(built, "said", ".txt");
        Files.write(input, in);
        Process ran = new ProcessBuilder(command).redirectInput(input.toFile())
                .redirectError(said.toFile()).start();
        byte[] out = ran.getInputStream().readAllBytes();
        int exit = ran.waitFor();
        return new Ran(exit, out, Files.readString(said));
    }

    /** Runs the same call with the Go tool and with the module, and checks
     *  that the results are equal. */
    private static Ran both(String tool, byte[] in, String... flags) throws Exception {
        List<String> native_ = new ArrayList<>(List.of(built.resolve(tool).toString()));
        native_.addAll(List.of(flags));
        List<String> module = new ArrayList<>(List.of("node",
                built.resolve("ymxs-node.mjs").toString(), tool));
        module.addAll(List.of(flags));
        Ran executable = ran(in, native_);
        Ran wasm = ran(in, module);
        assertEquals(executable.exit(), wasm.exit(), tool + " exits the same: "
                + executable.said() + " | " + wasm.said());
        assertArrayEquals(executable.out(), wasm.out(), tool + " writes the same bytes");
        assertEquals(executable.said(), wasm.said(), tool + " reports the same");
        return wasm;
    }

    @Test
    void everyTuneOfTheDocumentsConvertsAsTheExecutablesDo() throws Exception {
        List<Path> tunes;
        try (Stream<Path> at = Files.list(Path.of("doc/tunes"))) {
            tunes = at.filter(one -> one.toString().matches(".*\\.(json|ymxs)")).sorted().toList();
        }
        assertTrue(tunes.size() >= 7, () -> "doc/tunes has " + tunes.size()
                + " tunes as JSON; the check is asleep");
        for (Path tune : tunes) {
            byte[] json = Files.readAllBytes(tune);
            both("ymxs-check", json);
            both("ymxs-csv-to-json", both("ymxs-json-to-csv", json).out());
        }
        both("ymxs-merge", (Files.readString(tunes.get(0)) + Files.readString(tunes.get(1)))
                .getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void aDumpConvertsAsTheExecutableDoes() throws Exception {
        byte[] dump = Files.readAllBytes(Path.of("src/test/resources/packed.ym"));
        for (String[] flags : new String[][] {{}, {"-r"}, {"-r2"}, {"-silent"}}) {
            assertEquals(0, both("ym-to-ymxs", dump, flags).exit());
        }
        for (String[] flags : new String[][] {{"-r-1"}, {"-r4"}, {"-r", "-r2"}}) {
            assertEquals(2, both("ym-to-ymxs", dump, flags).exit());
        }
        both("ym-to-ymxs", org.ymxs.ym.Dumps.lean().bytes(), "-r8");
    }

    /** The module passes the shared cases of ym-to-ymxs (tools.md 11.4). */
    @Test
    void theSharedCasesPassInTheModule() throws Exception {
        build(Map.of(), "-o", built + "/", "./cases/check");
        Ran check = ran(new byte[0], List.of(built.resolve("check").toString(), "node",
                built.resolve("ymxs-node.mjs").toString(), "ym-to-ymxs"));
        String lines = new String(check.out(), StandardCharsets.UTF_8);
        assertEquals(0, check.exit(), lines + check.said());
        assertTrue(lines.matches("check: \\d+ cases pass\n"), lines);
    }

    @Test
    void anErrorAWrongCallAndTheHelpAreTheSame() throws Exception {
        byte[] neither = "not a file of any of these".getBytes(StandardCharsets.US_ASCII);
        for (String tool : TOOLS) {
            assertEquals(1, both(tool, neither).exit());
            assertEquals(2, both(tool, neither, "-zz").exit());
            Ran help = both(tool, new byte[0], "-help");
            assertEquals(0, help.exit());
            assertArrayEquals(Help.text(tool), help.out());
            assertEquals(tool + " " + Help.version() + "\n", new String(
                    both(tool, new byte[0], "-version").out(), StandardCharsets.UTF_8));
        }
        // 1,001 levels are an error (json.md 1.3), and 20,000 once ended the
        // module with a RangeError
        for (int arrays : new int[] {1000, 20_000}) {
            assertEquals(1, both("ymxs-check", ("{\"note\": " + "[".repeat(arrays)
                    + "]".repeat(arrays) + "}").getBytes(StandardCharsets.US_ASCII)).exit());
        }
    }

    /** A call that leaves its input unread ends while the input is still open
     *  (tools.md 3.2, 3.8 and 13.1). */
    @Test
    void aCallThatReadsNoInputDoesNotWaitForIt() throws Exception {
        String node = built.resolve("ymxs-node.mjs").toString();
        for (List<String> call : List.of(List.of("node", node, "ymxs-check", "-help"),
                List.of("node", node, "ymxs-check", "-zz"),
                List.of("node", node, "ymxs-play"))) {
            Path said = Files.createTempFile(built, "said", ".txt");
            // the input is a pipe that this test does not close before the end
            Process ran = new ProcessBuilder(call).redirectErrorStream(true)
                    .redirectOutput(said.toFile()).start();
            try {
                assertTrue(ran.waitFor(20, TimeUnit.SECONDS), call + " waits for its input");
            } finally {
                ran.destroyForcibly();
            }
            assertEquals(call.contains("-help") ? 0 : 2, ran.exitValue());
        }
    }

    /** The Go tool and the module report a closed pipe (tools.md 3.5). */
    @Test
    void aClosedPipeIsReported() throws Exception {
        PipeTest.closedPipe(built, built.resolve("ymxs-check").toString());
        PipeTest.closedPipe(built, "node", built.resolve("ymxs-node.mjs").toString(),
                "ymxs-check");
    }

    /** A directory as standard input is a failed read (tools.md 3.4). */
    @Test
    void aFailedReadIsReported() throws Exception {
        for (String tool : TOOLS) {
            for (List<String> call : List.of(List.of(built.resolve(tool).toString()),
                    List.of("node", built.resolve("ymxs-node.mjs").toString(), tool))) {
                List<String> whole = new ArrayList<>(List.of("sh", "-c", "exec \"$@\" < .", "sh"));
                whole.addAll(call);
                Ran ran = ran(new byte[0], whole);
                assertEquals(2, ran.exit(), ran.said());
                assertTrue(ran.said().startsWith(tool + ": cannot read standard input: "),
                        ran.said());
            }
        }
    }

    /** A first argument that is not the name of a tool is an error, and the
     *  line has the five names (tools.md 13.1). */
    @Test
    void aCallOfAnUnknownToolListsTheTools() throws Exception {
        String line = Files.readString(Path.of("doc/tools.md")).lines()
                .filter(one -> one.startsWith("    ymxs: ")).findFirst().orElseThrow().strip();
        assertTrue(line.endsWith(": " + String.join(", ", TOOLS)), line);
        String node = built.resolve("ymxs-node.mjs").toString();
        for (List<String> call : List.of(List.of("node", node),
                List.of("node", node, "ymxs-play", "-silent"))) {
            Ran ran = ran(new byte[0], call);
            assertEquals(2, ran.exit());
            assertEquals(line, ran.said().strip());
            assertEquals(0, ran.out().length);
        }
    }

    /** The library under Node and in a page (ymxs.test.mjs). */
    @Test
    void theLibraryRunsTheTools() throws Exception {
        ProcessBuilder call = new ProcessBuilder("node", "--test",
                "--test-timeout=60000", "src/test/js/ymxs.test.mjs").redirectErrorStream(true);
        call.environment().put("YMXS_LIBRARY", built.toString());
        Process ran = call.start();
        String said = new String(ran.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, ran.waitFor(), said);
        assertTrue(said.contains("pass 13"), said);
    }
}
