package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Metadata;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Scale;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Tune;

/**
 * Compares doc/SPEC.md and the other documents with the code.
 *
 * <p>Section 1 of SPEC.md quotes the types from {@code YMXS.java}. The quote
 * must be equal to that file without its comments, so a change of the types
 * fails here until the document has it too. That also shows that the quoted
 * Java compiles.
 */
final class SpecTest {

    @Test
    void tablesHaveHeadersAndConsistentWidths() throws IOException {
        Figures.checkTables(Files.readString(Path.of("README.md")), "README.md");
        try (Stream<Path> files = Files.walk(Path.of("doc"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".md")).toList()) {
                Figures.checkTables(Files.readString(file), file.toString());
            }
        }
    }

    /**
     * Every message in a table of the documents must be in both trees. A
     * change of a message in one of them, or only in a document, fails here.
     * Only the words between the values of a message are compared.
     */
    @Test
    void everyLineATableReportsReadsTheSameInBothTrees() throws IOException {
        String java = tree(Path.of("src/main/java/org/ymxs"), ".java");
        String go = tree(Path.of("go"), ".go");
        List<String> missing = new ArrayList<>();
        Set<String> parts = new HashSet<>();
        int read = 0;
        for (Path at : List.of(Path.of("doc/SPEC.md"), Path.of("doc/tools.md"),
                Path.of("doc/json.md"), Path.of("doc/csv.md"), Path.of("doc/ym.md"))) {
            for (Reported one : reported(Files.readString(at))) {
                String part = longest(one.said());
                if (part.isEmpty()) {
                    continue;
                }
                read++;
                if (BUILT.contains(part)) {
                    parts.add(part);
                    continue;
                }
                // a table without a column for each tree is about both
                if (!"Go".equals(one.tree()) && !java.contains(part)) {
                    missing.add(at + " reports \"" + one.said() + "\" and the Java tree"
                            + " lacks \"" + part + "\"");
                }
                if (!"Java".equals(one.tree()) && !go.contains(part)) {
                    missing.add(at + " reports \"" + one.said() + "\" and the Go tree"
                            + " lacks \"" + part + "\"");
                }
            }
        }
        assertTrue(missing.isEmpty(), () -> String.join("\n", missing));
        assertTrue(read >= 20, "the tables report " + read + " lines of the tools");
        assertEquals(BUILT, parts, "a text of the list is in a table");
    }

    /** The longest words of the messages that a tree builds from parts, so
     *  that it does not have them as one text, and of code in a table that is
     *  not a message. */
    private static final Set<String> BUILT = Set.of(
            "the tune has no rows: a clock reads one",
            "the source has no rows: a clock reads one",
            ": this row sets the tone period of voice",
            "of them set the tone period of voice",
            "of them while voice",
            ", and a shape is -",
            ", and this reads ymxs",
            "a tree of one\\ntwo, and this reads ymxs",
            "claim, and version",
            "restore, and version",
            "note, and version",
            "detune, and version",
            "syncs, and version",
            "syncSteps, and version",
            "evenSyncs, and version",
            "sets an effect at row",
            "table, and a timer is timerA to timerD",
            "format is null, and this form requires a text",
            "rows is null, and this form requires a whole number",
            "values is null, and this form requires an array",
            "entries is null, and this form requires an array",
            "floor(k * n /");

    /** A message in a table, and the tree of its column, or null where the
     *  table has no such columns. */
    private record Reported(String said, @Nullable String tree) {
    }

    /** A value in a message: a name in capitals, a register, a timer, a
     *  number, or a text between quotes. */
    private static final String VALUES = "\\b(?!JSON\\b|UTF\\b)[A-Z]+\\b|\\bi\\b"
            + "|\\b(?:set)?R[nm]\\b|\\brN(?::k)?\\b|\\btimerT\\b|[0-9][0-9,]*|<\\w+>|\"";

    /** The longest run of words between the values in a message, or an empty
     *  text where it only has values and short runs. */
    private static String longest(String said) {
        String longest = "";
        for (String part : said.split(VALUES)) {
            String one = part.strip();
            if (one.length() >= 12 && one.length() > longest.length()) {
                longest = one;
            }
        }
        return longest;
    }

    /** The messages in the tables of a document. A message is code of three
     *  words or more that begins with a lower case letter. It is in the last
     *  cell of a row, or in the cell of a tree where the table has a column
     *  for each tree. */
    private static List<Reported> reported(String document) {
        List<Reported> out = new ArrayList<>();
        String[] header = new String[0];
        for (String line : document.split("\n")) {
            String row = line.strip();
            if (!row.startsWith("|") || !row.endsWith("|")) {
                header = new String[0];
                continue;
            }
            String[] cells = row.substring(1, row.length() - 1).split("\\|");
            if (header.length == 0) {
                header = cells;
                continue;
            }
            if (cells.length > 0 && cells[0].strip().startsWith("---")) {
                continue;
            }
            for (int i = 0; i < cells.length; i++) {
                String tree = null;
                for (int of = 0; of < header.length && of < cells.length; of++) {
                    if (of == i && header[of].contains("Java")) {
                        tree = "Java";
                    } else if (of == i && header[of].contains("Go")) {
                        tree = "Go";
                    }
                }
                if (tree == null && i != cells.length - 1) {
                    continue;
                }
                Matcher said = Pattern.compile("`([^`]+)`").matcher(cells[i]);
                while (said.find()) {
                    String one = said.group(1);
                    if (one.split("\\s+").length >= 3 && Character.isLowerCase(one.charAt(0))) {
                        out.add(new Reported(one, tree));
                    }
                }
            }
        }
        return out;
    }

    /** All files of a tree as one text, in which a string that is split over
     *  several lines is one string. */
    private static String tree(Path at, String ending) throws IOException {
        StringBuilder out = new StringBuilder();
        try (Stream<Path> found = Files.walk(at)) {
            for (Path one : found.filter(p -> p.toString().endsWith(ending)).toList()) {
                out.append(Files.readString(one)).append('\n');
            }
        }
        return out.toString().replaceAll("\"\\s*\\+\\s*\"", "");
    }

    private static final Path SPEC = Path.of("doc/SPEC.md");
    private static final Path SOURCE = Path.of("src/main/java/org/ymxs/YMXS.java");

    /**
     * Calculates the table of 3.5.3, the row on which a source begins. A
     * deferred start without {@code placeReset} begins at R modulo R'
     * (3.5.3). Any other start without it begins at P modulo R', which is P
     * where R' is R or more (3.4.3). With {@code placeReset} both begin
     * at row 0.
     */
    @Test
    void theTableOfTheRowASourceBeginsAtFollowsTheRule() throws IOException {
        String spec = Files.readString(SPEC);
        String section = spec.substring(spec.indexOf("**3.5.3**"),
                spec.indexOf("**3.5.4**"));
        Matcher row = Pattern.compile("^\\| (\\d+) \\| (\\d+) \\| ([^|]+) \\| (\\d+) \\| (\\d+) \\|$",
                Pattern.MULTILINE).matcher(section);
        int rows = 0;
        while (row.find()) {
            int was = Integer.parseInt(row.group(1));
            int now = Integer.parseInt(row.group(2));
            String atFrame = now >= was ? "P" : "P modulo " + now;
            assertEquals(atFrame, row.group(3).trim(), "a start at its frame, " + was + " to "
                    + now);
            assertEquals(was % now, Integer.parseInt(row.group(4)), "a deferred start, "
                    + was + " to " + now);
            assertEquals(0, Integer.parseInt(row.group(5)), "placeReset set, " + was + " to "
                    + now);
            rows++;
        }
        assertTrue(rows >= 4, "3.5.3's table read as " + rows + " rows");
    }

    /**
     * Calculates the table of 3.6.5, the volume that is written. With the
     * identity that is the key, and with {@code Vn} it is the key times n,
     * divided by 15 and rounded down. The sentence that defines {@code Vn} is
     * read too, so the test fails where only that sentence changes.
     */
    @Test
    void theTableOfTheVolumeWrittenFollowsTheRule() throws IOException {
        String spec = Files.readString(SPEC);
        int from = spec.indexOf("**3.6.5");
        assertTrue(from >= 0, SPEC + " has no 3.6.5");
        String section = spec.substring(from, spec.indexOf("\n---\n", from));
        assertEquals(List.of("0 to 15", "`floor(k * n / 15)`"),
                Figures.row(section, "Transformation", "`Vn`"));
        Matcher header = Pattern.compile("^\\| part((?: \\| key \\d+)+) \\|$",
                Pattern.MULTILINE).matcher(section);
        assertTrue(header.find(), "3.6.5's table has a column a key");
        List<Integer> keys = new ArrayList<>();
        Matcher key = Pattern.compile("key (\\d+)").matcher(header.group(1));
        while (key.find()) {
            keys.add(Integer.parseInt(key.group(1)));
        }
        Matcher row = Pattern.compile("^\\| (the identity|`V(\\d+)`)((?: \\| \\d+)+) \\|$",
                Pattern.MULTILINE).matcher(section);
        int rows = 0;
        boolean identity = false;
        while (row.find()) {
            String[] cells = row.group(3).substring(" | ".length()).split(" \\| ");
            assertEquals(keys.size(), cells.length, row.group(1) + " has a cell a key");
            for (int at = 0; at < keys.size(); at++) {
                int k = keys.get(at);
                int written = row.group(2) == null ? k : k * Integer.parseInt(row.group(2)) / 15;
                assertEquals(written, Integer.parseInt(cells[at].strip()), row.group(1)
                        + " at key " + k);
            }
            identity |= row.group(2) == null;
            rows++;
        }
        assertTrue(identity, "3.6.5's table has a row for the identity");
        assertTrue(rows >= 4, "3.6.5's table read as " + rows + " rows");
    }

    /**
     * Calculates every entry of a few scales with the rule of 3.10.2, and
     * compares them with those of {@link Tunes#periods}. For each octave that
     * the clause lists there are two scales, each with the highest
     * {@code period} of its row. The other numbers of the clause are read too:
     * the limits, the highest first periods and the distance from the curve.
     */
    @Test
    void theEntriesOfAScaleFollowTheRule() throws IOException {
        String clause = section(SPEC, "**3.10.2", "**3.10.3");
        String said = clause.replaceAll("\\s+", " ");
        int tone = most(clause, "`period`, tone scale");
        int buzzer = most(clause, "`period`, buzzer scale");
        assertEquals(List.of(), scaled(new Scale(tone, 128)));
        assertEquals(1, scaled(new Scale(tone + 1, 128)).size(), "a higher period is an error");
        assertEquals(Integer.MAX_VALUE, buzzer);
        String octaves = Figures.row(clause, "Field", "`octave`").getLast();
        assertEquals(List.of("tone scale: an octave of 3 entries: it has "
                + octaves.replaceAll("(\\d),(\\d)", "$1$2")), scaled(new Scale(tone, 3)));

        Matcher distance = Pattern.compile("differs by less than ([\\d.]+) from the curve")
                .matcher(said);
        assertTrue(distance.find(), "3.10.2 has the distance from the curve");
        for (String octave : octaves.split(", | or ")) {
            for (int period : List.of(tone, buzzer)) {
                Scale scale = new Scale(period, Integer.parseInt(octave.replace(",", "")));
                int[] periods = Tunes.periods(scale, Tunes.LAST_NOTE + 1);
                for (int k = 0; k < periods.length; k++) {
                    assertEquals(entry(scale, k)[5], periods[k], "entry " + k + " of " + scale);
                    assertTrue(k == 0 || periods[k] <= periods[k - 1], "entry " + k);
                    double curve = period / 65_536.0 * Math.pow(2, -(double) k / scale.octave());
                    assertTrue(Math.abs(curve - periods[k])
                            < Double.parseDouble(distance.group(1)), "entry " + k);
                }
            }
        }
        assertTrue(said.contains("Entry 0 is at most "
                + number(Tunes.periods(new Scale(tone, 128), 1)[0]) + " in the tone scale and "
                + number(Tunes.periods(new Scale(buzzer, 128), 1)[0]) + " in the buzzer scale"));
        assertTrue(said.contains(number((long) (8_388_608 * (1 - Math.pow(2, -1 / 128.0))))
                + " is 8,388,608 × (1 - 2^(-1 / 128)), rounded down"));
    }

    /** The highest {@code period} in the row of 3.10.2 with this label. */
    private static int most(String clause, String label) {
        String values = Figures.row(clause, "Field", label).getLast();
        assertTrue(values.startsWith("1 to "), label);
        return Integer.parseInt(values.substring("1 to ".length()).replace(",", ""));
    }

    /** The errors of a tune with this tone scale. */
    private static List<String> scaled(Scale scale) {
        return Check.of(new Tune(new Metadata("", "", ""), 50, List.of(), List.of(),
                Tunes.once(List.of(Tunes.EMPTY)), Optional.of(scale),
                Optional.empty(), List.of()));
    }

    /** The numbers of 3.10.2 for entry {@code k}: o, j, i, D(j), v and the
     *  period. */
    private static long[] entry(Scale scale, int k) {
        long octave = scale.octave();
        long n = octave / 128;
        long o = k / octave;
        long j = k % octave / n;
        long i = k % octave % n;
        long p = scale.period();
        long down = down(p, octave);
        for (long line = 0; line < j; line++) {
            p -= n * down;
            down = down(p, octave);
        }
        long v = p - i * down;
        return new long[] {o, j, i, down, v, ((o < 31 ? v >> o : 0) + 32_768) / 65_536};
    }

    /** D(j) of 3.10.2, for a line that begins at {@code p}. */
    private static long down(long p, long octave) {
        long low = p % 65_536 * 45_303;
        long sum = p / 65_536 * 45_303 + low / 65_536;
        assertTrue(p < 1L << 31 && low < 1L << 32 && sum < 1L << 32, "the limits of 3.10.2");
        return sum / octave;
    }

    /** A number as the documents have it, with a comma for each thousand. */
    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** Numbers as a sentence has them, such as {@code 0, 1 and 2}. */
    private static String list(List<Integer> values) {
        List<String> said = values.stream().map(SpecTest::number).toList();
        return String.join(", ", said.subList(0, said.size() - 1)) + " and " + said.getLast();
    }

    /**
     * Calculates the tables of 3.10.8 from the tune {@code pitch.json} of the
     * conformance kit: a few entries of its tone scale, and the writes of two
     * starts. The numbers in the sentences of 3.10.8 and 3.10.9 are those of
     * the tune too.
     */
    @Test
    void theExampleOfThePitchTargetsFollowsTheRule() throws IOException {
        Tune tune = Tunes.tune(Text.read(Files.readString(
                Path.of("doc/conformance/tunes/pitch.json"))), 1);
        String clause = section(SPEC, "**3.10.8", "\n---\n");
        String said = clause.replaceAll("\\s+", " ");
        Scale tone = tune.toneScale().orElseThrow();
        int[] periods = Tunes.periods(tone, Tunes.LAST_NOTE + 1);
        var entries = Figures.rows(clause, "Entry");
        assertTrue(entries.size() >= 4, "3.10.8 has " + entries.size() + " entries");
        entries.forEach((label, cells) -> {
            int k = Integer.parseInt(label.replace(",", ""));
            assertEquals(Arrays.stream(entry(tone, k)).mapToObj(SpecTest::number).toList(),
                    cells, "entry " + k);
            assertEquals(number(periods[k]), cells.getLast(), "entry " + k);
        });
        assertEquals(writes(tune, 0, Timer.A, clause), Figures.rows(clause, "Timer A"));
        assertEquals(writes(tune, 2, Timer.C, clause), Figures.rows(clause, "Timer C"));

        Tunes.Kept a = kept(tune, 0, Timer.A);
        Tunes.Kept c = kept(tune, 2, Timer.C);
        Scale buzzer = tune.buzzerScale().orElseThrow();
        for (String sentence : List.of(
                "a tone scale with `period` " + number(tone.period()) + " and `octave` "
                        + number(tone.octave()) + ". Its first period is " + number(periods[0])
                        + ", and n is " + tone.octave() / 128 + ".",
                "On row 0 Timer A starts source 1, levels " + list(rows(tune, 1).stream()
                        .map(List::getFirst).toList()) + ", on `pitchToneA` with both resets."
                        + " The note is " + number(a.note().orElseThrow()) + ", and detune "
                        + a.detune().orElseThrow() + " has the entries "
                        + list(steps(tune, a)) + ".",
                "On row 2 Timer C starts source 3, rows " + String.join(" and ",
                        rows(tune, 3).stream().map(row -> "(" + row.get(0) + ", " + row.get(1)
                                + ")").toList()) + ", on `pitchBuzzer`. The buzzer scale has"
                        + " `period` " + number(buzzer.period()) + " and `octave` "
                        + number(buzzer.octave()) + ", the note is "
                        + number(c.note().orElseThrow()) + ", and detune "
                        + c.detune().orElseThrow() + " has the entries " + list(steps(tune, c))
                        + ".",
                "At " + tone.octave() + " entries an octave, a detune of "
                        + list(steps(tune, kept(tune, 1, Timer.B))) + " has")) {
            assertTrue(said.contains(sentence), "3.10.8 and 3.10.9 lack: " + sentence);
        }
    }

    /** Calculates the numbers of the last paragraph of 3.10.8 from the tune
     *  {@code pitch-mapping.json} of the conformance kit: the mapped levels of
     *  Timer A, and the mapped levels, the entry and the mapped shapes of
     *  Timer C (3.10.4). */
    @Test
    void theExampleOfTheTwoPartsFollowsTheRule() throws IOException {
        Tune tune = Tunes.tune(Text.read(Files.readString(
                Path.of("doc/conformance/tunes/pitch-mapping.json"))), 1);
        String said = section(SPEC, "[pitch-mapping.json]", "**3.10.9").replaceAll("\\s+", " ");
        Tunes.Kept a = kept(tune, 4, Timer.A);
        Tunes.Kept c = kept(tune, 4, Timer.C);
        List<List<Integer>> levels = rows(tune, 1);
        List<List<Integer>> shapes = rows(tune, 3);
        List<Integer> different = levels.stream().map(List::getFirst).distinct().sorted()
                .toList();
        assertEquals(3, steps(tune, a).size());
        List<Integer> mapped = shapes.stream().map(row -> Tunes.level(tune, c, row)).distinct()
                .toList();
        assertEquals(1, mapped.size(), "one level for Timer C");
        for (String sentence : List.of(
                "On row 4 Timer A plays the levels " + list(levels.stream().map(List::getFirst)
                        .toList()) + " with a detune of three entries. Level part "
                        + a.levelPart().orElseThrow() + " maps the levels " + different.getFirst()
                        + " to " + different.getLast() + " to " + list(different.stream()
                                .map(one -> Tunes.level(tune, a, List.of(one))).toList()) + ".",
                "Timer C plays the rows " + String.join(" and ", shapes.stream().map(row -> "("
                        + row.get(0) + ", " + row.get(1) + ")").toList()) + " on `pitchBuzzer`"
                        + " with note " + number(c.note().orElseThrow()) + ", level part "
                        + c.levelPart().orElseThrow() + " and shape part "
                        + c.shapePart().orElseThrow() + ". Both levels map to "
                        + mapped.getFirst() + ", so each tick writes the period of entry "
                        + number(c.note().orElseThrow() + steps(tune, c).get(mapped.getFirst()))
                        + ". The shapes map to " + list(shapes.stream()
                                .map(row -> Tunes.shape(tune, c, row)).toList()) + ".")) {
            assertTrue(said.contains(sentence), "3.10.8 lacks: " + sentence);
        }
    }

    /** The values that a timer keeps after this row. */
    private static Tunes.Kept kept(Tune tune, int row, Timer timer) {
        return Objects.requireNonNull(Tunes.kept(Tunes.rows(tune)).get(row).get(timer));
    }

    /** The entries of the detune that a timer keeps. */
    private static List<Integer> steps(Tune tune, Tunes.Kept kept) {
        return tune.detunes().get(kept.detune().orElseThrow() - 1).entries();
    }

    private static List<List<Integer>> rows(Tune tune, int source) {
        return Objects.requireNonNull(Tunes.source(tune, source)).table().rows();
    }

    /** The lines of a table of 3.10.8, for the start of {@code timer} on this
     *  row: the write at its frame (3.10.5), and those of its ticks up to the
     *  end of the source (3.10.4). */
    private static Map<String, List<String>> writes(Tune tune, int row, Timer timer,
            String clause) {
        Tunes.Kept kept = kept(tune, row, timer);
        Start start = assertInstanceOf(Start.class,
                Tunes.rows(tune).get(row).operations().get(timer));
        Target target = kept.target().orElseThrow();
        List<Register> registers = Tunes.registers(target);
        assertTrue(clause.contains("| Timer " + timer + " | Source row | Level | Entry | Period"
                + " | " + registers.get(1) + " | " + registers.get(0)), "the header of a table");
        int[] periods = Tunes.periods(Tunes.scale(tune, target).orElseThrow(),
                Tunes.LAST_NOTE + 1);
        List<List<Integer>> rows = rows(tune, start.source());
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (int tick = 0; tick <= rows.size(); tick++) {
            int at = tick == 0 ? rows.size() - 1 : tick - 1;
            List<Integer> values = rows.get(at);
            int entry = kept.note().orElseThrow() + steps(tune, kept).get(values.get(0));
            List<String> cells = new ArrayList<>(List.of(number(at), number(values.get(0)),
                    number(entry), number(periods[entry]), number(periods[entry] / 256),
                    number(periods[entry] % 256)));
            if (values.size() > 1) {
                cells.add(tick == 0 ? "-" : number(values.get(1)));
            }
            out.put(tick == 0 ? "Frame " + row : "Tick " + tick, cells);
        }
        return out;
    }

    /** The Java code in the document, without its fences. */
    private static String quoted() throws IOException {
        List<String> lines = Files.readAllLines(SPEC);
        int from = lines.indexOf("```java");
        assertTrue(from >= 0, SPEC + " has no Java block");
        int to = lines.subList(from + 1, lines.size()).indexOf("```") + from + 1;
        assertTrue(to > from, SPEC + " has a Java block that does not end");
        return String.join("\n", lines.subList(from + 1, to)).strip() + "\n";
    }

    /** The source file without its comments, and with one empty line where
     *  several are left. */
    private static String declared() throws IOException {
        List<String> out = new ArrayList<>();
        boolean skip = false;
        for (String line : Files.readAllLines(SOURCE)) {
            String said = line.strip();
            if (said.startsWith("/*")) {
                skip = true;
            }
            if (skip) {
                if (said.endsWith("*/")) {
                    skip = false;
                }
                continue;
            }
            if (line.isBlank() && !out.isEmpty() && out.get(out.size() - 1).isBlank()) {
                continue;
            }
            out.add(line);
        }
        return String.join("\n", out).strip() + "\n";
    }

    @Test
    void theBlockInSectionOneIsTheSourceWithTheJavadocOff() throws IOException {
        assertEquals(declared(), quoted(),
                SPEC + " section 1 is not " + SOURCE + " with the javadoc off");
    }

    /** The Java code is in SPEC.md only, since a second copy would have to be
     *  kept up to date too. */
    @Test
    void theRecordsAreListedInOneDocument() throws IOException {
        List<String> also = new ArrayList<>();
        try (Stream<Path> tree = Files.walk(Path.of("."))) {
            for (Path at : tree.filter(Files::isRegularFile)
                    .filter(one -> one.toString().endsWith(".md"))
                    .filter(one -> !one.toString().contains("/target/"))
                    .sorted().toList()) {
                if (at.normalize().equals(SPEC.normalize())) {
                    continue;
                }
                String said = Files.readString(at);
                if (said.contains("record Multi(") || said.contains("record Row(")) {
                    also.add(at.toString());
                }
            }
        }
        assertTrue(also.isEmpty(), () -> "the records are listed in " + also
                + " as well as in " + SPEC + ", which is one thing said twice");
    }

    /** The quoted code compiles as it is: every record has a body, every enum
     *  all its values, and no import is missing. */
    @Test
    void theBlockIsJavaThatCompiles() throws IOException {
        String java = quoted();
        assertTrue(java.startsWith("package org.ymxs;"), "the block opens with the package");
        for (String needed : List.of("import java.util.List;", "import java.util.Map;",
                "import java.util.Optional;", "import java.util.OptionalInt;")) {
            assertTrue(java.contains(needed), "the block imports what it names: " + needed);
        }
        assertTrue(!java.contains("..."), "an ellipsis is not Java: write the constants out");
        List<String> lines = java.lines().map(String::strip).toList();
        for (int at = 0; at < lines.size(); at++) {
            String said = lines.get(at);
            if (said.startsWith("record ") || said.startsWith("sealed interface ")) {
                // the parameters end on this line, and the implements clause
                // and the body are on the next
                boolean next = said.endsWith(")") && at + 1 < lines.size()
                        && lines.get(at + 1).startsWith("implements ")
                        && lines.get(at + 1).endsWith("{ }");
                assertTrue(said.endsWith("{ }") || said.endsWith("(")
                        || said.endsWith(",") || said.contains("{ }") || next,
                        "a declaration on one line has a body: " + said);
            }
        }
        // the braces are in balance, so the interface and every body end
        long open = java.chars().filter(c -> c == '{').count();
        long close = java.chars().filter(c -> c == '}').count();
        assertEquals(open, close, "the braces of the block balance");
    }

    /** The numbers of the clauses in a document: {@code **N.N**} and
     *  {@code ## N.N}. The number of a section counts too. */
    private static Set<String> clausesOf(String said) {
        Set<String> out = new HashSet<>();
        Matcher m = Pattern.compile("(?m)^(?:\\*\\*|#+ )R?(\\d+(?:\\.\\d+)*)").matcher(said);
        while (m.find()) {
            String clause = m.group(1);
            out.add(clause);
            for (int dot = clause.indexOf('.'); dot > 0; dot = clause.indexOf('.', dot + 1)) {
                out.add(clause.substring(0, dot));
            }
        }
        return out;
    }

    /**
     * Every clause number in brackets, such as {@code (2.2)}, is a clause of
     * the document. A reader of the conformance kit once found a reference to
     * a clause that did not exist.
     */
    @Test
    void everyCitationLandsOnAClause() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path at : List.of(Path.of("doc/SPEC.md"), Path.of("doc/json.md"),
                Path.of("doc/csv.md"), Path.of("doc/ym.md"), Path.of("doc/tools.md"))) {
            String said = Files.readString(at);
            Set<String> clauses = clausesOf(said);
            Matcher m = Pattern.compile("\\((\\d+(?:\\.\\d+){1,3})\\)").matcher(said);
            while (m.find()) {
                if (!clauses.contains(m.group(1))) {
                    wrong.add(at + " cites (" + m.group(1) + "), which is no clause of it");
                }
            }
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    /** csv.md 5.4 has the same message as tools.md 7.4, without the name of
     *  the tool. */
    @Test
    void theLineOfTheCsvEmitterIsTheLineOfToolsSevenFour() throws IOException {
        String tool = "ymxs-json-to-csv: ";
        Matcher line = Pattern.compile("\n    " + Pattern.quote(tool) + "(.*)<value>\n")
                .matcher(section(Path.of("doc/tools.md"), "**7.4**", "## 8."));
        assertTrue(line.find(), "tools.md 7.4 has no line of " + tool);
        String emitter = section(Path.of("doc/csv.md"), "**5.4**", "**5.5**");
        assertEquals(List.of("`" + line.group(1) + "<value>`"),
                Figures.row(emitter, "Error", "Multiline value"));
        assertTrue(emitter.contains("SPEC.md 1.12"));
    }

    /** The text of {@code at} from the first {@code from} to the first
     *  {@code to} after it. */
    private static String section(Path at, String from, String to) throws IOException {
        String said = Files.readString(at);
        int start = said.indexOf(from);
        assertTrue(start >= 0, at + " has no " + from);
        int end = said.indexOf(to, start + from.length());
        assertTrue(end >= 0, at + " has no " + to + " after " + from);
        return said.substring(start, end);
    }

    /** The messages in the table of {@code section}, which are the code in
     *  the last cell of each row. */
    private static List<String> lines(String section) {
        List<String> out = new ArrayList<>();
        for (String line : section.split("\n")) {
            String row = line.strip();
            if (row.length() < 2 || !row.startsWith("|") || !row.endsWith("|")) {
                continue;
            }
            String last = row.substring(row.lastIndexOf('|', row.length() - 2) + 1,
                    row.length() - 1);
            Matcher span = Pattern.compile("`([^`]+)`").matcher(last);
            while (span.find()) {
                out.add(span.group(1));
            }
        }
        return out;
    }

    /** A message from a table as a regular expression, where a word in
     *  capital letters, {@code Rn} and {@code setRn} match any text. */
    private static String pattern(String line) {
        StringBuilder out = new StringBuilder();
        Matcher any = Pattern.compile("\\b(?:set)?Rn\\b|\\b[A-Z]+\\b").matcher(line);
        int at = 0;
        while (any.find()) {
            out.append(Pattern.quote(line.substring(at, any.start()))).append(".*");
            at = any.end();
        }
        return out.append(Pattern.quote(line.substring(at))).toString();
    }

    /** Whether {@code reported} is one of {@code lines}, with any number of
     *  the {@code prefixes} before it. Each is a {@link #pattern}. */
    private static boolean carries(List<String> lines, List<String> prefixes,
            String reported) {
        String before = prefixes.isEmpty() ? "" : "(?:" + String.join("|",
                prefixes.stream().map(SpecTest::pattern).toList()) + ")*";
        for (String line : lines) {
            if (Pattern.compile(before + pattern(line)).matcher(reported).matches()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The messages that {@code ParityTest} expects in two of its tests are in
     * the documents: for a source with another number of values than its
     * target, and for a line feed in a name. They are copied here by hand, so
     * a change there needs a change here. A message for JSON must be in
     * json.md 8.1, one for CSV in csv.md 5.1, and one about the tune in
     * SPEC.md 1.11, after the prefixes of 1.12. The message about the number
     * of values is in all three tables, since up to version 12 it is an error
     * of the form. SPEC.md 1.12, json.md 8.1 and csv.md 5.1 say how a line
     * feed in a name is written.
     */
    @Test
    void theDocumentsHaveTheLinesOfAWidthAndOfANameInAReportedLine() throws IOException {
        Path json = Path.of("doc/json.md");
        Path csv = Path.of("doc/csv.md");
        String json81 = section(json, "**8.1**", "**8.2**");
        String csv51 = section(csv, "**5.1**", "**5.2**");
        String spec111 = section(SPEC, "**1.11", "**1.12");
        String spec112 = section(SPEC, "**1.12", "\n---\n");
        List<String> prefixes = new ArrayList<>();
        Matcher prefix = Pattern.compile("`([^`]+: )`").matcher(spec112.replaceAll("\\s+", " "));
        while (prefix.find()) {
            prefixes.add(prefix.group(1));
        }
        assertTrue(prefixes.size() >= 4, "SPEC.md 1.12 read as " + prefixes.size()
                + " prefixes");

        String whole = ", and this form requires a whole number";
        String started = ", is started by no row, and a source a tune does not run is"
                + " dropped where this form is read";
        String used = ", is used by no row, and a transformation a tune does not map"
                + " through is dropped where this form is read";
        List<String> ofJson = new ArrayList<>(List.of(
                "a source of 1 values a row on setNoiseB, which reads 2",
                "a source of 2 values a row on setR8, which reads 1",
                "row 0 maps through transformation 2, and the tune has 1"));
        List<String> ofCsv = new ArrayList<>(ofJson);
        ofJson.add("Timer A's count at row 0 is \"x\"" + whole);
        ofCsv.add("count is \"x\"" + whole);
        List<String> ofStructure = new ArrayList<>(List.of(
                "tune 1: row 0: R9 is 0 to 31, and this row sets it to 40"));
        for (String escape : List.of("\\n", "\\r")) {
            ofJson.add("ha" + escape + "lf at entry 1 is 1e1" + whole);
            ofJson.add("a" + escape + "tone at row 1 is \"x\"" + whole);
            ofJson.add("source 2, id" + escape + "le" + started);
            ofJson.add("transformation 2, ot" + escape + "her" + used);
            ofStructure.add("tune 1: transformation 1, ha" + escape + "lf: entry 2 is 300,"
                    + " and an entry is 0 to 255");
        }
        ofCsv.add("source 2, id\\rle" + started);
        ofCsv.add("transformation 2, ot\\rher" + used);
        ofCsv.add("source a\\rtone has a row of several values, and version 3 has one value a"
                + " row");

        List<String> wrong = new ArrayList<>();
        for (String one : ofJson) {
            if (!carries(lines(json81), List.of(), one)) {
                wrong.add("json.md 8.1 lacks the line " + one);
            }
        }
        for (String one : ofCsv) {
            if (!carries(lines(csv51), List.of(), one)) {
                wrong.add("csv.md 5.1 lacks the line " + one);
            }
        }
        for (String one : ofStructure) {
            if (!carries(lines(spec111), prefixes, one)) {
                wrong.add("SPEC.md 1.11 and 1.12 lack the line " + one);
            }
        }
        if (lines(spec111).stream().noneMatch(one -> one.contains(
                "a source of W values a row on setRn, which reads U"))) {
            wrong.add("SPEC.md 1.11 lacks the line of a source of another width than its"
                    + " target, an error of the structure");
        }
        assertEquals(List.of("`\\n`", "`\\r`"), Figures.row(spec112, "Report field", "NAME"));
        for (String section : List.of(json81, csv51)) {
            assertTrue(section.replaceAll("\\s+", " ").contains("SPEC.md 1.12"));
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }
}
