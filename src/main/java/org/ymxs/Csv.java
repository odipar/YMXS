package org.ymxs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.CopyFromFrame;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Mapping;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Pair;
import org.ymxs.YMXS.Part;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Single;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Three;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Triple;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Two;
import org.ymxs.YMXS.Voice;
import org.jspecify.annotations.Nullable;

/**
 * The other form: a tune as tables, for reading in a spreadsheet
 * (doc/csv.md). It writes what {@link Text} writes, and both read into the
 * same structure.
 *
 * <p>A line beginning {@link #TABLE} opens a table and names it. The line
 * after it names the columns, and every line after that is one row of the
 * table, in ordinary comma-separated values, until the next such line. The
 * column names are over the cells they name.
 *
 * <pre>
 *   ### tune
 *   title,composer,writer,rate,rows,repeat
 *   Circus Attractions #2,Mad Max,ym-to-ymxs,50,4,0
 * </pre>
 *
 * <p>These are ordinary tables, and they are the tables {@link Json}
 * writes as JSON: one form follows from the other. A row of a tune is a
 * row here, with a column a register, and an empty cell is a register the
 * row does not set.
 *
 * <p>Blocks after a tune block belong to that tune. Value blocks append
 * rows to the preceding source; entry blocks append lookup entries to
 * the preceding transformation. Position determines these relationships.
 * A mapping cell is 0 for identity at every value, or space-separated
 * part numbers when transformation lookups are used. The first and last
 * cells are the rows of a cut.
 */
public final class Csv {

    /** What a line opening a table begins with. */
    public static final String TABLE = "### ";

    private Csv() {
    }

    // ---------------------------------------------------------------- out

    /** {@code multi} as tables. */
    public static String write(Multi multi) {
        StringBuilder out = new StringBuilder();
        table(out, "multi", "format", "version", "tunes");
        row(out, Json.FORMAT, Json.VERSION, multi.tunes().size());
        for (Tune tune : multi.tunes()) {
            tune(out, tune);
        }
        return out.toString();
    }

    /** One tune: its `tune` table, then the tables that belong to it. */
    private static void tune(StringBuilder out, Tune tune) {
        table(out, "tune", "title", "composer", "writer", "rate", "rows", "repeat");
        row(out, tune.title(), tune.composer(), tune.writer(), tune.rate(),
                Tunes.size(tune.table()), repeat(tune.table()));

        List<Source> sources = Tunes.sources(tune);
        for (Source source : sources) {
            table(out, "source", "name", "repeat");
            row(out, Tunes.name(source), repeat(Tunes.rows(source)));
            // 3.6: the cells are row and value, and value2 and value3
            // where the source has two or three values a row
            // 3.6: the cell is value where the source has one value a
            // row, and value1 to valueU where it has more
            List<Object> named = new ArrayList<>(List.of("value", "row"));
            if (Tunes.columns(source) == 1) {
                named.add("value");
            } else {
                for (int at = 1; at <= Tunes.columns(source); at++) {
                    named.add("value" + at);
                }
            }
            table(out, named.toArray());
            List<List<Integer>> lines = Tunes.rows(source).rows();
            for (int line = 0; line < lines.size(); line++) {
                List<Object> cells = new ArrayList<>();
                cells.add(line);
                cells.addAll(lines.get(line));
                row(out, cells.toArray());
            }
        }

        // 3.11, 3.12: a transformation opens a block of its name, and its
        // entries are a block after it, a row line a key
        List<Transformation> transformations = Tunes.transformations(tune);
        for (Transformation transformation : transformations) {
            table(out, "transformation", "name");
            row(out, transformation.name());
            table(out, "entry", "key", "entry");
            List<Integer> entries = transformation.entries();
            for (int key = 0; key < entries.size(); key++) {
                row(out, key, entries.get(key));
            }
        }

        List<Row> rows = Tunes.rows(tune);
        // a voice's sync cell where some row syncs that voice, and its sync
        // length cell where its sync length at some row is other than 1 (3.8)
        List<Voice> synced = new ArrayList<>();
        List<Voice> stepped = new ArrayList<>();
        for (Voice voice : Voice.values()) {
            if (rows.stream().anyMatch(row -> row.syncs().contains(voice))) {
                synced.add(voice);
            }
            if (rows.stream().anyMatch(row -> Tunes.steps(row, voice) != 1)) {
                stepped.add(voice);
            }
        }
        List<Object> named = new ArrayList<>(List.of("registers", "row"));
        for (Register register : Register.values()) {
            named.add(Json.name(register));
        }
        for (Voice voice : synced) {
            named.add(name(voice));
        }
        for (Voice voice : stepped) {
            named.add(steps(voice));
        }
        table(out, named.toArray());
        for (int line = 0; line < rows.size(); line++) {
            Row row = rows.get(line);
            Map<Register, Integer> sets = row.registers();
            if (sets.isEmpty() && row.syncs().isEmpty()
                    && stepped.stream().allMatch(voice -> Tunes.steps(row, voice) == 1)) {
                continue;
            }
            List<Object> said = new ArrayList<>(List.of((Object) line));
            for (Register register : Register.values()) {
                said.add(sets.containsKey(register) ? sets.get(register) : "");
            }
            for (Voice voice : synced) {
                said.add(row.syncs().contains(voice) ? 1 : "");
            }
            for (Voice voice : stepped) {
                int steps = Tunes.steps(row, voice);
                said.add(steps == 1 ? "" : steps);
            }
            row(out, said.toArray());
        }

        for (Timer timer : Timer.values()) {
            timer(out, timer, rows, sources, transformations);
        }
    }

    /** One timer's table, written where some row acts on that timer, with
     *  every column of {@link Json#COLUMNS} after {@code row}. The values
     *  are the ones {@link Json} writes, and a cell is empty where that
     *  form writes {@code -1} (6.2, 6.3). */
    private static void timer(StringBuilder out, Timer timer, List<Row> rows,
                              List<Source> sources, List<Transformation> transformations) {
        boolean any = false;
        for (Row row : rows) {
            if (row.operations().containsKey(timer)) {
                any = true;
                break;
            }
        }
        if (!any) {
            return;
        }
        List<Object> named = new ArrayList<>(List.of("timer" + timer.name(), "row"));
        named.addAll(Json.COLUMNS);
        table(out, named.toArray());
        for (int line = 0; line < rows.size(); line++) {
            Operation effect = rows.get(line).operations().get(timer);
            if (effect == null) {
                continue;
            }
            List<Object> cells = new ArrayList<>(List.of((Object) line));
            for (int at = 0; at < Json.COLUMNS.size(); at++) {
                cells.add("");
            }
            Change change;
            switch (effect) {
                case Start start -> {
                    cells.set(1, Tunes.number(sources, start.connection()));
                    cells.set(2, Tunes.number(Tunes.target(start.connection())));
                    cells.set(7, flag(start.deferred()));
                    change = start.change();
                }
                case Change one -> change = one;
                case Stop ignored -> {
                    cells.set(11, flag(true));
                    row(out, cells.toArray());
                    continue;
                }
            }
            change.prescaler().ifPresent(prescaler -> cells.set(3, Chip.divides(prescaler)));
            change.count().ifPresent(count -> cells.set(4, count));
            cells.set(5, flag(change.timerReset()));
            cells.set(6, flag(change.placeReset()));
            change.mapping().ifPresent(mapping -> cells.set(8, mapping(mapping,
                    transformations)));
            change.cut().ifPresent(cut -> {
                cells.set(9, cut.first());
                cells.set(10, cut.last());
            });
            row(out, cells.toArray());
        }
    }

    /** The cell of a field that is set or clear: 1, or empty (6.3). */
    private static String flag(boolean set) {
        return set ? "1" : "";
    }

    /**
     * Encodes an mapping with only identity parts as the cell 0.
     * Otherwise, writes space-separated part numbers: 0 for identity
     * and the transformation number for a lookup (csv.md 6.3).
     */
    private static String mapping(Mapping mapping, List<Transformation> transformations) {
        if (Tunes.isIdentity(mapping)) {
            return "0";
        }
        List<String> numbers = new ArrayList<>();
        for (Part part : mapping.parts()) {
            numbers.add(String.valueOf(Tunes.number(transformations, part)));
        }
        return String.join(" ", numbers);
    }

    /** A line opening a table and naming its columns, after a blank line. */
    private static void table(StringBuilder out, Object... named) {
        if (out.length() > 0) {
            out.append('\n');
        }
        out.append(TABLE.strip()).append(' ').append(named[0]).append('\n');
        row(out, Arrays.copyOfRange(named, 1, named.length));
    }

    /** One row, each cell quoted where it has a comma, a quote or a
     *  leading or trailing white space, and a row of one empty cell as
     *  {@code ""}: a reader skips a blank line (2.1, 2.5). */
    private static void row(StringBuilder out, Object... cells) {
        for (int at = 0; at < cells.length; at++) {
            out.append(at > 0 ? "," : "").append(cell(String.valueOf(cells[at])));
        }
        if (cells.length == 1 && String.valueOf(cells[0]).isEmpty()) {
            out.append("\"\"");
        }
        out.append('\n');
    }

    /** {@code said} as a cell. A text with a line feed or a carriage
     *  return in it is the error of 5.4, the text in its line written as
     *  {@link Check#named} writes a name, so the line is one line. */
    private static String cell(String said) {
        if (said.indexOf('\n') >= 0 || said.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("a value with a line feed or a carriage return"
                    + " in it, which this form cannot write: " + Check.named(said));
        }
        boolean quote = said.indexOf(',') >= 0 || said.indexOf('"') >= 0
                || !said.equals(trimmed(said)) || said.startsWith("#");
        return quote ? '"' + said.replace("\"", "\"\"") + '"' : said;
    }

    private static String repeat(Table<?> table) {
        return table.repeat().isPresent() ? String.valueOf(table.repeat().getAsInt()) : "";
    }

    // ----------------------------------------------------------------- in

    /** One table: its name, its column names, and its rows. */
    private record Block(String name, List<String> columns, List<List<String>> rows) {

        /** The cell {@code named} of {@code row}, or empty text where the
         *  table defines no such column. */
        String of(List<String> row, String named) {
            int at = columns.indexOf(named);
            return at < 0 || at >= row.size() ? "" : row.get(at);
        }
    }

    /** The multi in {@code text}.
     *
     * @throws IllegalArgumentException where the text is not this form, or
     *     is a structure no player plays
     */
    public static Multi read(String text) {
        List<Block> sections = sections(text);
        if (sections.isEmpty() || !sections.get(0).name().equals("multi")) {
            throw new IllegalArgumentException("the first table is not \"" + TABLE
                    + "multi\"");
        }
        Block multi = sections.get(0);
        if (multi.rows().size() != 1) {
            throw new IllegalArgumentException("the multi table has " + multi.rows().size()
                    + " rows, and one row opens it");
        }
        String format = multi.of(multi.rows().get(0), "format");
        if (!format.equals(Json.FORMAT)) {
            throw new IllegalArgumentException("a text of " + format + ", and this reads "
                    + Json.FORMAT);
        }
        int version = number(multi.of(multi.rows().get(0), "version"), "version");
        if (version < Json.OLDEST || version > Json.VERSION) {
            throw new IllegalArgumentException("version " + version + ", and this reads "
                    + Json.READS);
        }
        List<Tune> tunes = new ArrayList<>();
        int at = 1;
        while (at < sections.size()) {
            if (!sections.get(at).name().equals("tune")) {
                throw new IllegalArgumentException("a \"" + TABLE + sections.get(at).name()
                        + "\" table before any tune opens");
            }
            int from = at++;
            List<Block> mine = new ArrayList<>();
            while (at < sections.size() && !sections.get(at).name().equals("tune")) {
                mine.add(sections.get(at));
                at++;
            }
            tunes.add(tune(sections.get(from), mine, tunes.size() + 1, version));
        }
        return Check.must(new Multi(tunes));
    }

    /** One source out of its name, its rows and its repeat: a row of one
     *  value where the value block has the `value` cell alone, and of two
     *  or three where it has `value2` and `value3` (3.6). A file of
     *  version 3 has one value a row (json.md 2.4). A line of an error has
     *  the name through {@link Check#named} (5.1). */
    private static Source source(String name, List<List<Integer>> rows,
            OptionalInt repeat, int version) {
        for (List<Integer> row : rows) {
            if (row.size() != rows.get(0).size()) {
                throw new IllegalArgumentException("source " + Check.named(name)
                        + " has rows of " + rows.get(0).size() + " and of " + row.size()
                        + " values, and a source has one shape");
            }
            if (row.size() > 1 && version < Json.SEVERAL) {
                throw new IllegalArgumentException("source " + Check.named(name)
                        + " has a row of several values, and version " + version
                        + " has one value a row");
            }
        }
        if (rows.isEmpty() || rows.get(0).size() == 1) {
            return new Single(name, new Table<>(
                    rows.stream().map(row -> row.get(0)).toList(), repeat));
        }
        if (rows.get(0).size() == 2) {
            return new Pair(name, new Table<>(rows.stream()
                    .map(row -> new Two(row.get(0), row.get(1))).toList(), repeat));
        }
        return new Triple(name, new Table<>(rows.stream()
                .map(row -> new Three(row.get(0), row.get(1), row.get(2))).toList(),
                repeat));
    }

    /** One tune, from the table that opens it and the tables after it. A
     *  source opens a `source` table, and the values after it belong to
     *  that source. */
    private static Tune tune(Block told, List<Block> mine, int number, int version) {
        if (told.rows().size() != 1) {
            throw new IllegalArgumentException("tune " + number + " is opened by "
                    + told.rows().size() + " rows, and one row opens it");
        }
        List<String> one = told.rows().get(0);
        int count = number(told.of(one, "rows"), "rows");
        List<String> names = new ArrayList<>();
        List<OptionalInt> repeats = new ArrayList<>();
        List<List<List<Integer>>> values = new ArrayList<>();
        List<String> mapped = new ArrayList<>();
        List<List<Integer>> entries = new ArrayList<>();
        List<Map<Register, Integer>> registers = empty(count, Register.class);
        List<Map<Timer, Operation>> operations = empty(count, Timer.class);
        List<Set<Voice>> syncs = new ArrayList<>();
        List<Map<Voice, Integer>> lengths = empty(count, Voice.class);
        for (int at = 0; at < count; at++) {
            syncs.add(EnumSet.noneOf(Voice.class));
        }
        List<Block> acts = new ArrayList<>();
        for (Block block : mine) {
            switch (block.name()) {
                case "source" -> {
                    if (block.rows().size() != 1) {
                        throw new IllegalArgumentException("tune " + number + " opens a"
                                + " source with " + block.rows().size() + " rows, and"
                                + " one row opens it");
                    }
                    names.add(block.of(block.rows().get(0), "name"));
                    repeats.add(maybe(block.of(block.rows().get(0), "repeat")));
                    values.add(new ArrayList<>());
                }
                case "value" -> {
                    if (values.isEmpty()) {
                        throw new IllegalArgumentException("tune " + number + " opens values"
                                + " before any source");
                    }
                    List<List<Integer>> last = values.get(values.size() - 1);
                    for (List<String> line : block.rows()) {
                        List<Integer> row = new ArrayList<>();
                        // the first value is the value cell where it is
                        // filled, and the value1 cell otherwise (3.6), read
                        // as a whole number whether filled or empty (5.2)
                        String first = block.of(line, "value");
                        String named = "value";
                        if (first.isEmpty()) {
                            first = block.of(line, "value1");
                            named = "value1";
                        }
                        row.add(number(first, named));
                        for (int at = 2; at <= 3; at++) {
                            String cell = block.of(line, "value" + at);
                            if (!cell.isEmpty()) {
                                row.add(number(cell, "value" + at));
                            }
                        }
                        last.add(row);
                    }
                }
                // in a file of version 6 or before either block is a block
                // of any other name (3.10, 4.1 step 5)
                case "transformation" -> {
                    if (version < Json.MAPPED) {
                        throw absent(number, block);
                    }
                    if (block.rows().size() != 1) {
                        throw new IllegalArgumentException("tune " + number + " opens a"
                                + " transformation with " + block.rows().size() + " rows,"
                                + " and one row opens it");
                    }
                    mapped.add(block.of(block.rows().get(0), "name"));
                    entries.add(new ArrayList<>());
                }
                case "entry" -> {
                    if (version < Json.MAPPED) {
                        throw absent(number, block);
                    }
                    if (entries.isEmpty()) {
                        throw new IllegalArgumentException("tune " + number + " opens entries"
                                + " before any transformation");
                    }
                    List<Integer> last = entries.get(entries.size() - 1);
                    for (List<String> line : block.rows()) {
                        last.add(number(block.of(line, "entry"), "entry"));
                    }
                }
                case "registers" -> {
                    for (Voice voice : Voice.values()) {
                        if (version < Json.SYNC && block.columns().contains(name(voice))) {
                            throw new IllegalArgumentException(name(voice) + ", and version "
                                    + version + " has no syncs");
                        }
                        if (version < Json.STEPS && block.columns().contains(steps(voice))) {
                            throw new IllegalArgumentException(steps(voice) + ", and version "
                                    + version + " has no sync lengths");
                        }
                        if (version != Json.EVEN && block.columns().contains(even(voice))) {
                            throw new IllegalArgumentException(even(voice) + ", and version "
                                    + version + " has no even syncs");
                        }
                    }
                    for (List<String> line : block.rows()) {
                        int at = row(count, block.of(line, "row"), "tune " + number
                                + " sets a row");
                        for (Register register : Register.values()) {
                            String cell = block.of(line, Json.name(register));
                            if (!cell.isEmpty()) {
                                registers.get(at).put(register,
                                        number(cell, Json.name(register)));
                            }
                        }
                        for (Voice voice : Voice.values()) {
                            String cell = block.of(line, name(voice));
                            if (cell.equals("1")) {
                                syncs.get(at).add(voice);
                            } else if (!cell.isEmpty()) {
                                throw new IllegalArgumentException(name(voice) + " at row "
                                        + at + " is " + cell + ", and a sync is 1 or empty");
                            }
                            // 3.8: 1 is the voice left out, and every other
                            // whole number its sync length
                            String stepsCell = block.of(line, steps(voice));
                            if (!stepsCell.isEmpty()) {
                                int length = number(stepsCell, steps(voice));
                                if (length == 1) {
                                    lengths.get(at).remove(voice);
                                } else {
                                    lengths.get(at).put(voice, length);
                                }
                            }
                            // 3.10: an even sync of version 11 is a sync
                            // length of 2
                            String evenCell = block.of(line, even(voice));
                            if (evenCell.equals("1")) {
                                lengths.get(at).put(voice, 2);
                            } else if (!evenCell.isEmpty()) {
                                throw new IllegalArgumentException(even(voice) + " at row "
                                        + at + " is " + evenCell
                                        + ", and an even sync is 1 or empty");
                            }
                        }
                    }
                }
                default -> {
                    if (!block.name().startsWith("timer")) {
                        throw absent(number, block);
                    }
                    acts.add(block);
                }
            }
        }
        List<Source> sources = new ArrayList<>();
        for (int at = 0; at < names.size(); at++) {
            sources.add(source(names.get(at), values.get(at), repeats.get(at),
                    version));
        }
        List<Transformation> transformations = new ArrayList<>();
        for (int at = 0; at < mapped.size(); at++) {
            transformations.add(new Transformation(mapped.get(at), entries.get(at)));
        }
        for (Block block : acts) {
            Timer timer = timer(block.name(), number);
            for (List<String> line : block.rows()) {
                int at = row(count, block.of(line, "row"), "tune " + number
                        + " sets an effect");
                Operation effect = version >= Json.CHANGE
                        ? operation(block, line, sources, transformations, at, timer)
                        : effect(block, line, sources, transformations, at, version);
                if (effect == null) {
                    operations.get(at).remove(timer);
                } else {
                    operations.get(at).put(timer, effect);
                }
            }
        }
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            rows.add(new Row(registers.get(at), operations.get(at), syncs.get(at),
                    lengths.get(at)));
        }
        Tune tune = new Tune(told.of(one, "title"), told.of(one, "composer"),
                told.of(one, "writer"), number(told.of(one, "rate"), "rate"),
                new Table<>(rows, maybe(told.of(one, "repeat"))));
        List<String> wrong = Check.declared(sources, transformations, tune);
        if (!wrong.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", wrong));
        }
        return tune;
    }

    /** The error of a block of tune {@code number} whose name is outside
     *  the names of a block of a tune (4.1 step 5). */
    private static IllegalArgumentException absent(int number, Block block) {
        return new IllegalArgumentException("tune " + number + " opens a \"" + TABLE
                + block.name() + "\" table, which this form does not have");
    }

    /** The timer a table of that name is for. */
    private static Timer timer(String table, int tune) {
        String said = table.substring("timer".length());
        for (Timer timer : Timer.values()) {
            if (timer.name().equals(said)) {
                return timer;
            }
        }
        throw new IllegalArgumentException("tune " + tune + " opens a \"" + TABLE + table
                + "\" table, and a timer is timerA to timer"
                + Timer.values()[Timer.values().length - 1]);
    }

    /** One row's operation on the effect of one timer in a file of version
     *  3 to 12, its target, its deferral, its mapping and its cut read
     *  against the version (json.md 2.4), and a start's source verified to
     *  have the values a row its target reads as the start is built (5.1).
     *  A start sets every field, a retune is a change of the prescaler and
     *  the count with its resets, and a remap and a recut a change of the
     *  mapping and of the cut, both resets clear. */
    private static Operation effect(Block acts, List<String> one, List<Source> sources,
            List<Transformation> transformations, int at, int version) {
        int shape = number(acts.of(one, "shape"), "shape");
        return switch (shape) {
            case Json.START -> {
                int number = number(acts.of(one, "source"), "source");
                // source 0 is copy from frame, from version 9 (3.10, SPEC.md 3.8)
                boolean copy = number == 0 && version >= Json.FRAME;
                if (!copy && (number < 1 || number > sources.size())) {
                    throw new IllegalArgumentException("row " + at + " starts source "
                            + number + ", and the tune runs " + sources.size());
                }
                Target target = Json.target(number(acts.of(one, "target"), "target"), version);
                Prescaler prescaler = Chip.prescaler(number(acts.of(one, "prescaler"),
                        "prescaler"));
                int count = number(acts.of(one, "count"), "count");
                boolean timerReset = flag(acts.of(one, "timerReset"));
                boolean placeReset = flag(acts.of(one, "placeReset"));
                boolean deferred = version >= Json.DEFERRED && flag(acts.of(one, "deferred"));
                Mapping mapping = version >= Json.MAPPED
                        ? mapping(acts.of(one, "mapping"), at, transformations)
                        : Tunes.NO_PARTS;
                if (copy) {
                    yield Tunes.copying(target, prescaler, count, timerReset, placeReset,
                            deferred, mapping, cut(acts, one));
                }
                yield Tunes.starting(target, sources.get(number - 1), prescaler, count,
                        timerReset, placeReset, deferred, mapping,
                        version >= Json.CUT
                                ? cut(acts, one)
                                : Tunes.whole(sources.get(number - 1)));
            }
            case Json.RETUNE -> Tunes.retune(
                    Chip.prescaler(number(acts.of(one, "prescaler"), "prescaler")),
                    number(acts.of(one, "count"), "count"),
                    flag(acts.of(one, "timerReset")), flag(acts.of(one, "placeReset")));
            case Json.STOP -> Tunes.STOP;
            case Json.REMAP -> {
                if (version < Json.MAPPED) {
                    throw shape(at, shape, version);
                }
                yield Tunes.remap(mapping(acts.of(one, "mapping"), at, transformations));
            }
            case Json.RECUT -> {
                if (version < Json.CUT) {
                    throw shape(at, shape, version);
                }
                yield Tunes.recut(cut(acts, one));
            }
            default -> throw shape(at, shape, version);
        };
    }

    /**
     * One row's operation on the effect of one timer in a file of version
     * 13, or null where every cell of the row line is empty (3.9). The
     * cells are read in the order of {@link Json#COLUMNS}, each verified as
     * it is read, an empty cell a field the row leaves; then the row line,
     * as json.md 6.2 reads a row: a stop sets no other cell, a start alone
     * sets a target or a deferral, and a cut is its first row and its last
     * row together.
     */
    private static @Nullable Operation operation(Block acts, List<String> one,
            List<Source> sources, List<Transformation> transformations, int at,
            Timer timer) {
        String said = acts.of(one, "source");
        int source = said.isEmpty() ? Json.NONE : number(said, "source");
        if (!said.isEmpty() && (source < 0 || source > sources.size())) {
            throw new IllegalArgumentException("row " + at + " starts source " + source
                    + ", and the tune runs " + sources.size());
        }
        String targetCell = acts.of(one, "target");
        @Nullable Target target = targetCell.isEmpty() ? null
                : Json.target(number(targetCell, "target"), Json.VERSION);
        String divides = acts.of(one, "prescaler");
        Optional<Prescaler> prescaler = divides.isEmpty() ? Optional.empty()
                : Optional.of(Chip.prescaler(number(divides, "prescaler")));
        String counted = acts.of(one, "count");
        OptionalInt count = counted.isEmpty() ? OptionalInt.empty()
                : OptionalInt.of(number(counted, "count"));
        boolean timerReset = set(acts, one, "timerReset", at, timer);
        boolean placeReset = set(acts, one, "placeReset", at, timer);
        boolean deferred = set(acts, one, "deferred", at, timer);
        String mapped = acts.of(one, "mapping");
        Optional<Mapping> mapping = mapped.isEmpty() ? Optional.empty()
                : Optional.of(mapping(mapped, at, transformations));
        String first = acts.of(one, "first");
        int from = first.isEmpty() ? Json.NONE : number(first, "first");
        String last = acts.of(one, "last");
        int to = last.isEmpty() ? Json.NONE : number(last, "last");
        boolean stop = set(acts, one, "stop", at, timer);
        List<Boolean> sets = List.of(!said.isEmpty(), target != null, prescaler.isPresent(),
                count.isPresent(), timerReset, placeReset, deferred, mapping.isPresent(),
                !first.isEmpty(), !last.isEmpty());
        if (stop) {
            int other = sets.indexOf(true);
            if (other >= 0) {
                throw new IllegalArgumentException("row " + at + " stops Timer " + timer
                        + " and sets " + Json.COLUMNS.get(other)
                        + ", and a stop sets no field");
            }
            return Tunes.STOP;
        }
        if (said.isEmpty()) {
            for (int column : List.of(1, 6)) {
                if (sets.get(column)) {
                    throw new IllegalArgumentException("row " + at + " sets "
                            + Json.COLUMNS.get(column) + " on Timer " + timer
                            + " without a source, and " + Json.COLUMNS.get(column)
                            + " is a field of a start");
                }
            }
        }
        if (first.isEmpty() != last.isEmpty()) {
            throw new IllegalArgumentException(Json.half(at, timer, !first.isEmpty()));
        }
        if (!sets.contains(true)) {
            return null;
        }
        Change change = new Change(prescaler, count, mapping,
                first.isEmpty() ? Optional.empty() : Optional.of(new Cut(from, to)),
                timerReset, placeReset);
        if (said.isEmpty()) {
            return change;
        }
        // a start reads its target cell as a whole number, so an empty one is
        // the line of an empty cell (5.1)
        Target on = target != null ? target
                : Json.target(number(targetCell, "target"), Json.VERSION);
        if (source == 0) {
            return new Start(new CopyFromFrame(on), deferred, change);
        }
        return Tunes.starting(on, sources.get(source - 1), deferred, change);
    }

    /** A cell of a field that is set or clear in a file of version 13: 1
     *  where it is set, and empty where it is clear (3.9). */
    private static boolean set(Block acts, List<String> one, String named, int at,
            Timer timer) {
        String cell = acts.of(one, named);
        if (cell.equals("1")) {
            return true;
        }
        if (!cell.isEmpty()) {
            throw new IllegalArgumentException("timer" + timer + " " + named + " at row " + at
                    + " is " + cell + ", and " + named + " is 1 or empty");
        }
        return false;
    }

    /** The cut of a start or a recut: the {@code first} cell, then the
     *  {@code last} cell, each a whole number. Its range against the source
     *  is an error of the structure (5.3). */
    private static Cut cut(Block acts, List<String> one) {
        int first = number(acts.of(one, "first"), "first");
        return new Cut(first, number(acts.of(one, "last"), "last"));
    }

    /** The name of a voice's sync cell in the registers table: {@code
     *  syncA}, {@code syncB} or {@code syncC} (3.8). */
    static String name(Voice voice) {
        return "sync" + voice.name();
    }

    /** The cell of a voice's sync length in the registers block, {@code
     *  syncStepsA} to {@code syncStepsC} (3.8). */
    static String steps(Voice voice) {
        return "syncSteps" + voice.name();
    }

    /** The cell of a voice's even sync in the registers block of a file of
     *  version 11, {@code evenSyncA} to {@code evenSyncC} (3.10). */
    static String even(Voice voice) {
        return "evenSync" + voice.name();
    }

    /** The error of a shape outside the shapes of {@code version}. */
    private static IllegalArgumentException shape(int at, int shape, int version) {
        return new IllegalArgumentException("row " + at + " sets shape " + shape
                + " of an effect, and a shape is " + Json.START + ", " + Json.RETUNE
                + Json.shapes(version));
    }

    /**
     * Reads a mapping cell by splitting at white space and requiring
     * whole numbers. A single 0 means identity for every value.
     * Otherwise, reject all-zero lists, then resolve each part number
     * against the transformation list (csv.md 3.10).
     */
    private static Mapping mapping(String cell, int at, List<Transformation> transformations) {
        List<Integer> numbers = new ArrayList<>();
        for (String part : split(cell)) {
            try {
                numbers.add(whole(part));
            } catch (NumberFormatException wrong) {
                numbers.clear();
                break;
            }
        }
        if (numbers.isEmpty()) {
            throw new IllegalArgumentException("mapping is \"" + cell + "\", and this form"
                    + " requires a whole number a part");
        }
        if (numbers.stream().allMatch(number -> number == 0)) {
            if (numbers.size() == 1) {
                return Tunes.NO_PARTS;
            }
            throw new IllegalArgumentException("mapping is \"" + cell + "\", and a mapping"
                    + " of the identity in every part is 0");
        }
        List<Part> parts = new ArrayList<>();
        for (int number : numbers) {
            parts.add(Json.part(number, at, transformations));
        }
        return new Mapping(parts);
    }

    /** The text between the runs of white space of a cell, the white space
     *  before the first and after the last removed. */
    private static List<String> split(String cell) {
        List<String> out = new ArrayList<>();
        StringBuilder one = new StringBuilder();
        for (int at = 0; at < cell.length(); at++) {
            char c = cell.charAt(at);
            if (white(c)) {
                if (one.length() > 0) {
                    out.add(one.toString());
                    one.setLength(0);
                }
            } else {
                one.append(c);
            }
        }
        if (one.length() > 0) {
            out.add(one.toString());
        }
        return out;
    }

    private static int row(int rows, String said, String what) {
        int at = number(said, "row");
        if (at < 0 || at >= rows) {
            throw new IllegalArgumentException(what + " at row " + at + ", and the tune runs "
                    + rows + " rows");
        }
        return at;
    }

    private static <K extends Enum<K>, V> List<Map<K, V>> empty(int rows, Class<K> of) {
        List<Map<K, V>> out = new ArrayList<>();
        for (int at = 0; at < rows; at++) {
            out.add(new EnumMap<>(of));
        }
        return out;
    }

    private static int number(String said, String what) {
        try {
            return whole(trimmed(said));
        } catch (NumberFormatException wrong) {
            throw new IllegalArgumentException(what + " is \"" + said
                    + "\", and this form requires a whole number");
        }
    }

    /** A whole number (1.7) with its white space removed: an optional
     *  {@code +} or {@code -} and the digits {@code 0} to {@code 9}, in 32
     *  bits.
     *
     * @throws NumberFormatException where {@code said} is no such number
     */
    private static int whole(String said) {
        int digits = said.startsWith("+") || said.startsWith("-") ? 1 : 0;
        if (digits == said.length()) {
            throw new NumberFormatException(said);
        }
        for (int at = digits; at < said.length(); at++) {
            if (said.charAt(at) < '0' || said.charAt(at) > '9') {
                throw new NumberFormatException(said);
            }
        }
        return Integer.parseInt(said);
    }

    /** Whether {@code c} is white space: a character of the Unicode
     *  property White_Space (1.3). */
    static boolean white(int c) {
        return c >= 0x09 && c <= 0x0D || c == 0x20 || c == 0x85 || c == 0xA0 || c == 0x1680
                || c >= 0x2000 && c <= 0x200A || c == 0x2028 || c == 0x2029 || c == 0x202F
                || c == 0x205F || c == 0x3000;
    }

    /** {@code said} with the white space before and after it removed. */
    static String trimmed(String said) {
        int from = 0;
        int to = said.length();
        while (from < to && white(said.charAt(from))) {
            from++;
        }
        while (to > from && white(said.charAt(to - 1))) {
            to--;
        }
        return said.substring(from, to);
    }

    /** A cell of 1 or 0, as {@link Json} writes one. */
    private static boolean flag(String said) {
        return number(said, "true or false") == 1;
    }

    private static OptionalInt maybe(String said) {
        return said.isEmpty() ? OptionalInt.empty() : OptionalInt.of(number(said, "repeat"));
    }

    /** The tables in the text, in file order. */
    private static List<Block> sections(String text) {
        List<Block> out = new ArrayList<>();
        Block here = null;
        // The table whose column names the next line is, none where the
        // line is a row of the table open.
        String naming = null;
        for (String line : text.split("\n", -1)) {
            if (trimmed(line).isEmpty()) {
                continue;
            }
            if (line.startsWith("###")) {
                if (naming != null) {
                    throw new IllegalArgumentException(unnamed(naming));
                }
                String name = trimmed(line.substring(3));
                if (name.isEmpty()) {
                    throw new IllegalArgumentException("a table with no name: " + line);
                }
                if (name.indexOf(',') >= 0) {
                    throw new IllegalArgumentException("the table name \"" + name
                            + "\" has a comma in it: a name is alone on its line, and"
                            + " the column names on the line after it");
                }
                here = new Block(name, new ArrayList<>(), new ArrayList<>());
                out.add(here);
                naming = name;
                continue;
            }
            if (here == null) {
                throw new IllegalArgumentException("a row before any table opens: " + line);
            }
            if (naming != null) {
                here.columns().addAll(cells(line));
                naming = null;
                continue;
            }
            here.rows().add(cells(line));
        }
        if (naming != null) {
            throw new IllegalArgumentException(unnamed(naming));
        }
        return out;
    }

    /** A table whose name is the last line of it. */
    private static String unnamed(String name) {
        return "the \"" + TABLE + name + "\" table names no columns: the line after the"
                + " name is the column names";
    }

    /** One line's cells; a quoted cell is its content, and two quotes
     *  inside one encode a single quote. */
    static List<String> cells(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder one = new StringBuilder();
        boolean quoted = false;
        for (int at = 0; at < line.length(); at++) {
            char c = line.charAt(at);
            if (quoted) {
                if (c == '"') {
                    if (at + 1 < line.length() && line.charAt(at + 1) == '"') {
                        one.append('"');
                        at++;
                    } else {
                        quoted = false;
                    }
                } else {
                    one.append(c);
                }
            } else if (c == '"' && one.length() == 0) {
                quoted = true;
            } else if (c == ',') {
                out.add(one.toString());
                one.setLength(0);
            } else {
                one.append(c);
            }
        }
        out.add(one.toString());
        return out;
    }
}
