package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;

/** Compares the list of the conformance kit with its tunes, and the records
 *  with those that {@link Record} makes. */
class ConformanceTest {

    private static final Path KIT_AT = Path.of("doc/conformance");

    private record Source(String name, int tune, int lines) {}

    private static final List<Source> KIT = List.of(
            new Source("four-rows", 1, 9),
            new Source("one-row", 1, 3),
            new Source("plays-once", 1, 6),
            new Source("four-timers", 1, 13),
            new Source("sources", 1, 11),
            new Source("registers", 1, 7),
            new Source("wrap", 1, 9),
            new Source("several", 1, 9),
            new Source("multi", 2, 6),
            new Source("deferred", 1, 17),
            new Source("transformations", 1, 12),
            new Source("cuts", 1, 11),
            new Source("copy-from-frame", 1, 11),
            new Source("sync", 1, 17),
            new Source("even-syncs", 1, 17),
            new Source("sync-steps", 1, 17),
            new Source("kept", 1, 17),
            new Source("claims", 1, 11),
            new Source("pitch", 1, 16),
            new Source("pitch-mapping", 1, 16));

    /** The tune of this case, read from the kit. */
    private static Tune tune(Source source) throws IOException {
        return Tunes.tune(Text.read(Files.readString(
                KIT_AT.resolve("tunes").resolve(source.name() + ".json"))), source.tune());
    }

    @Test
    void theReaderWritesTheKit() throws IOException {
        List<String> missing = new ArrayList<>();
        Files.createDirectories(KIT_AT.resolve("records"));
        for (Source source : KIT) {
            List<String> record = Record.record(tune(source), source.lines());
            assertEquals(source.lines(), record.size(),
                    source.name() + " records " + source.lines() + " lines (SPEC.md 7.5)");
            Path at = KIT_AT.resolve("records").resolve(source.name() + ".jsonl");
            String said = String.join("\n", record) + "\n";
            if (!Files.exists(at)) {
                Files.writeString(at, said, StandardCharsets.UTF_8);
                missing.add(source.name());
            } else {
                assertEquals(said, Files.readString(at, StandardCharsets.UTF_8),
                        at + " is the record of that tune");
            }
        }
        assertTrue(missing.isEmpty(), "the kit did not have the record of " + missing
                + ", and this run wrote it");
    }

    @Test
    void theTaskListsEveryInputAndWarning() throws IOException {
        var rows = Figures.rows(Files.readString(KIT_AT.resolve("TASK.md")), "File");
        var cases = Figures.rows(Files.readString(KIT_AT.resolve("SOURCES.md")), "Case");
        assertEquals(KIT.size(), rows.size());
        assertEquals(KIT.size(), cases.size());
        for (Source source : KIT) {
            String name = source.name();
            Multi multi = Text.read(Files.readString(KIT_AT.resolve("tunes/" + name + ".json")));
            boolean warning = multi.tunes().stream().anyMatch(t -> !Check.writing(t).isEmpty());
            assertEquals(List.of(Integer.toString(source.tune()), Integer.toString(source.lines()),
                    warning ? "Yes" : "-"), rows.get("`" + name + ".json`"), name);
            assertTrue(cases.containsKey("`" + name + "`"), name);
            try (Stream<String> lines = Files.lines(KIT_AT.resolve("records/" + name + ".jsonl"))) {
                assertEquals(source.lines(), lines.count(), name);
            }
        }
    }

    @Test
    void theReadmeSummarisesTheInputs() throws IOException {
        var lengths = new TreeSet<Integer>();
        var timers = new TreeSet<YMXS.Timer>();
        for (Source source : KIT) {
            Tune tune = tune(source);
            tune.table().rows().forEach(row -> timers.addAll(row.operations().keySet()));
            for (Transformation each : tune.transformations()) {
                lengths.add(each.entries().size());
            }
        }
        assertEquals(2, lengths.size());
        assertEquals(YMXS.Timer.values().length, timers.size());
        try (Stream<Path> files = Files.list(KIT_AT.resolve("tunes"))) {
            assertEquals(KIT.size(), files.filter(one -> one.toString().endsWith(".json")).count());
        }
        assertEquals(List.of(Integer.toString(KIT.size()), Integer.toString(timers.size()),
                String.join(", ", lengths.stream().map(String::valueOf).toList())),
                Figures.row(Files.readString(KIT_AT.resolve("README.md")), "Coverage", "Kit"));
    }
}
