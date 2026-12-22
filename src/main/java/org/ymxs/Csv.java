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
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;
import org.ymxs.Version12.Begin;
import org.ymxs.Version12.Other;
import org.ymxs.Version12.Remap;
import org.ymxs.Version12.Shape;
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
 * <p>A tune with an author has an {@code author} column after
 * {@code repeat}, and a tune with comments has a {@code comments} block
 * after its tune block, a row a line of the comments (csv.md 3.4).
 *
 * <p>Blocks after a tune block belong to that tune. Value blocks append
 * rows to the preceding source; entry blocks append lookup entries to
 * the preceding transformation. Position determines these relationships.
 * A mapping cell is the parts a row sets, a pair {@code rN:k} each,
 * register N through part k, separated by white space. The first and
 * last cells are the rows of a cut.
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
        if (tune.author().isEmpty()) {
            table(out, "tune", "title", "composer", "writer", "rate", "rows", "repeat");
            row(out, tune.title(), tune.composer(), tune.writer(), tune.rate(),
                    Tunes.size(tune.table()), repeat(tune.table()));
        } else {
            table(out, "tune", "title", "composer", "writer", "rate", "rows", "repeat",
                    "author");
            row(out, tune.title(), tune.composer(), tune.writer(), tune.rate(),
                    Tunes.size(tune.table()), repeat(tune.table()), tune.author());
        }
        if (!tune.comments().isEmpty()) {
            table(out, "comments", "line");
            for (String line : tune.comments().split("\n", -1)) {
                row(out, line);
            }
        }

        for (Source source : tune.sources()) {
            table(out, "source", "name", "repeat");
            row(out, source.name(), repeat(source.table()));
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
            List<List<Integer>> lines = source.table().rows();
            for (int line = 0; line < lines.size(); line++) {
                List<Object> cells = new ArrayList<>();
                cells.add(line);
                cells.addAll(lines.get(line));
                row(out, cells.toArray());
            }
        }

        // 3.11, 3.12: a transformation opens a block of its name, and its
        // entries are a block after it, a row line a key
        for (Transformation transformation : tune.transformations()) {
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
        // length cell where some row sets its sync length (3.8)
        List<Voice> synced = new ArrayList<>();
        List<Voice> stepped = new ArrayList<>();
        for (Voice voice : Voice.values()) {
            if (rows.stream().anyMatch(row -> row.syncs().contains(voice))) {
                synced.add(voice);
            }
            if (rows.stream().anyMatch(row -> row.syncSteps().containsKey(voice))) {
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
            if (sets.isEmpty() && row.syncs().isEmpty() && row.syncSteps().isEmpty()) {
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
                Integer steps = row.syncSteps().get(voice);
                said.add(steps == null ? "" : steps);
            }
            row(out, said.toArray());
        }

        for (Timer timer : Timer.values()) {
            timer(out, timer, rows);
        }
    }

    /** One timer's table, written where some row acts on that timer,
     *  claims it or restores it, with every column of {@link Json#COLUMNS}
     *  after {@code row}, {@code claimRestore} where some row claims or
     *  restores the timer. The values are the ones {@link Json} writes, and
     *  a cell is empty where that form writes {@code -1} (6.2, 6.3). */
    private static void timer(StringBuilder out, Timer timer, List<Row> rows) {
        boolean any = false;
        boolean explicit = false;
        for (Row row : rows) {
            any = any || acts(row, timer);
            explicit = explicit || row.claims().contains(timer)
                    || row.restores().contains(timer);
        }
        if (!any) {
            return;
        }
        List<String> columns = explicit ? Json.COLUMNS
                : Json.COLUMNS.subList(0, Json.CLAIM_RESTORE);
        List<Object> named = new ArrayList<>(List.of("timer" + timer.name(), "row"));
        named.addAll(columns);
        table(out, named.toArray());
        for (int line = 0; line < rows.size(); line++) {
            Row row = rows.get(line);
            if (!acts(row, timer)) {
                continue;
            }
            List<Object> cells = new ArrayList<>(List.of((Object) line));
            for (int at = 0; at < columns.size(); at++) {
                cells.add("");
            }
            int claimRestore = Json.claimRestore(row, timer);
            if (claimRestore != Json.NONE) {
                cells.set(1 + Json.CLAIM_RESTORE, claimRestore);
            }
            Operation effect = row.operations().get(timer);
            if (effect == null) {
                row(out, cells.toArray());
                continue;
            }
            Change change;
            switch (effect) {
                case Start start -> {
                    cells.set(1, start.source());
                    start.target().ifPresent(target -> cells.set(2, Tunes.number(target)));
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
            cells.set(8, mapping(change.mapping()));
            change.cut().ifPresent(cut -> {
                cells.set(9, cut.first());
                cells.set(10, cut.last());
            });
            row(out, cells.toArray());
        }
    }

    /** Whether {@code row} acts on {@code timer}, claims it or restores
     *  it, so that the timer's table has a row line for it. */
    private static boolean acts(Row row, Timer timer) {
        return row.operations().containsKey(timer) || row.claims().contains(timer)
                || row.restores().contains(timer);
    }

    /** The cell of a field that is set or clear: 1, or empty (6.3). */
    private static String flag(boolean set) {
        return set ? "1" : "";
    }

    /** The cell of a mapping: a pair {@code rN:k} for each part it sets,
     *  in register order, one space between two, and empty where it sets
     *  none (3.9). */
    private static String mapping(Map<Register, Integer> mapping) {
        List<String> pairs = new ArrayList<>();
        for (Map.Entry<Register, Integer> one : Tunes.ordered(mapping).entrySet()) {
            pairs.add(Json.name(one.getKey()) + ":" + one.getValue());
        }
        return String.join(" ", pairs);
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
        List<Block> sections = sections(Text.unmarked(text));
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
        return new Source(name, new Table<>(rows.stream().map(List::copyOf).toList(),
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
        if (count > Tunes.MOST_ROWS) {
            throw new IllegalArgumentException(Check.tooManyRows(count));
        }
        List<String> names = new ArrayList<>();
        List<OptionalInt> repeats = new ArrayList<>();
        List<List<List<Integer>>> values = new ArrayList<>();
        List<String> mapped = new ArrayList<>();
        List<List<Integer>> entries = new ArrayList<>();
        List<Map<Register, Integer>> registers = empty(count, Register.class);
        List<Map<Timer, Operation>> operations = empty(count, Timer.class);
        List<Map<Timer, Shape>> shapes = empty(count, Timer.class);
        List<Set<Voice>> syncs = new ArrayList<>();
        List<Map<Voice, Integer>> lengths = empty(count, Voice.class);
        List<Set<Timer>> claims = new ArrayList<>();
        List<Set<Timer>> restores = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            syncs.add(EnumSet.noneOf(Voice.class));
            claims.add(EnumSet.noneOf(Timer.class));
            restores.add(EnumSet.noneOf(Timer.class));
        }
        List<String> lines = new ArrayList<>();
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
                case "comments" -> {
                    for (List<String> line : block.rows()) {
                        lines.add(block.of(line, "line"));
                    }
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
                            // 3.8: a whole number is the sync length the row
                            // sets; in a file of version 12, 1 is the voice
                            // left out and every other whole number its
                            // sync length at the row
                            String stepsCell = block.of(line, steps(voice));
                            if (!stepsCell.isEmpty()) {
                                int length = number(stepsCell, steps(voice));
                                if (length == 1 && version < Json.CHANGE) {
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
            // 3.10: a claim or a restore column of another version
            String wrong = Json.claimError(block.columns()::contains, timer, version);
            if (wrong != null) {
                throw new IllegalArgumentException(wrong);
            }
            for (List<String> line : block.rows()) {
                int at = row(count, block.of(line, "row"), "tune " + number
                        + " sets an effect");
                if (version >= Json.CHANGE) {
                    Operation effect = operation(block, line, at, timer, version,
                            claims.get(at), restores.get(at));
                    if (effect == null) {
                        operations.get(at).remove(timer);
                    } else {
                        operations.get(at).put(timer, effect);
                    }
                } else {
                    shapes.get(at).put(timer, effect(block, line, sources, transformations,
                            at, version));
                }
            }
        }
        String title = told.of(one, "title");
        String composer = told.of(one, "composer");
        String writer = told.of(one, "writer");
        String author = told.of(one, "author");
        String comments = String.join("\n", lines);
        int rate = number(told.of(one, "rate"), "rate");
        OptionalInt repeat = maybe(told.of(one, "repeat"));
        if (version < Json.CHANGE) {
            return Tunes.credited(Version12.tune(title, composer, writer, rate, registers,
                    shapes, syncs, lengths, repeat, sources, transformations), author,
                    comments);
        }
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            rows.add(new Row(registers.get(at), operations.get(at), syncs.get(at),
                    lengths.get(at), claims.get(at), restores.get(at)));
        }
        return new Tune(title, composer, writer, rate, sources, transformations,
                new Table<>(rows, repeat), author, comments);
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
    private static Shape effect(Block acts, List<String> one, List<Source> sources,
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
                List<Integer> parts = version >= Json.MAPPED
                        ? mapping(acts.of(one, "mapping"), at, transformations)
                        : List.of();
                if (copy) {
                    yield new Begin(Tunes.FRAME, target, prescaler, count, timerReset,
                            placeReset, deferred, parts, cut(acts, one));
                }
                Source started = sources.get(number - 1);
                Cut cut = version >= Json.CUT ? cut(acts, one) : Tunes.whole(started);
                Json.fits(started, target);
                yield new Begin(number, target, prescaler, count, timerReset, placeReset,
                        deferred, parts, cut);
            }
            case Json.RETUNE -> new Other(Tunes.retune(
                    Chip.prescaler(number(acts.of(one, "prescaler"), "prescaler")),
                    number(acts.of(one, "count"), "count"),
                    flag(acts.of(one, "timerReset")), flag(acts.of(one, "placeReset"))));
            case Json.STOP -> new Other(Tunes.STOP);
            case Json.REMAP -> {
                if (version < Json.MAPPED) {
                    throw shape(at, shape, version);
                }
                yield new Remap(mapping(acts.of(one, "mapping"), at, transformations));
            }
            case Json.RECUT -> {
                if (version < Json.CUT) {
                    throw shape(at, shape, version);
                }
                yield new Other(Tunes.recut(cut(acts, one)));
            }
            default -> throw shape(at, shape, version);
        };
    }

    /**
     * One row's operation on the effect of one timer in a file of version
     * 13 to 15, or null where every cell of an operation in the row line is
     * empty (3.9). The cells are read in the order of {@link Json#COLUMNS},
     * each verified as it is read, an empty cell a field the row leaves, the
     * claim and the restore into {@code claims} and {@code restores}, from
     * {@code claim} and {@code restore} in a file of version 14, a later row
     * line of the row replacing them; then the row line, as json.md 6.2
     * reads a row: a stop sets no other cell of an operation, a start alone
     * sets a target or a deferral, and a cut is its first row and its last
     * row together. A source and a part are read into the structure as they
     * are, and one outside the lists of the tune is an error of the
     * structure (SPEC.md 1.11).
     */
    private static @Nullable Operation operation(Block acts, List<String> one, int at,
            Timer timer, int version, Set<Timer> claims, Set<Timer> restores) {
        String said = acts.of(one, "source");
        int source = said.isEmpty() ? Json.NONE : number(said, "source");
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
        Map<Register, Integer> mapping = mapped.isEmpty() ? Map.of() : pairs(mapped);
        String first = acts.of(one, "first");
        int from = first.isEmpty() ? Json.NONE : number(first, "first");
        String last = acts.of(one, "last");
        int to = last.isEmpty() ? Json.NONE : number(last, "last");
        boolean stop = set(acts, one, "stop", at, timer);
        claims.remove(timer);
        restores.remove(timer);
        if (version < Json.ONE_COLUMN) {
            if (set(acts, one, "claim", at, timer)) {
                claims.add(timer);
            }
            if (set(acts, one, "restore", at, timer)) {
                restores.add(timer);
            }
        } else {
            String cell = acts.of(one, "claimRestore");
            if (!List.of("", "1", "2", "3").contains(cell)) {
                throw new IllegalArgumentException("timer" + timer + " claimRestore at row "
                        + at + " is " + cell + ", and claimRestore is 1, 2, 3 or empty");
            }
            if (cell.equals("1") || cell.equals("3")) {
                claims.add(timer);
            }
            if (cell.equals("2") || cell.equals("3")) {
                restores.add(timer);
            }
        }
        List<Boolean> sets = List.of(!said.isEmpty(), target != null, prescaler.isPresent(),
                count.isPresent(), timerReset, placeReset, deferred, !mapped.isEmpty(),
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
        return new Start(source, Optional.ofNullable(target), deferred, change);
    }

    /** The parts of a mapping cell of a file of version 13 to 15: a pair
     *  {@code rN:k} each, N 0 to 13 and k a whole number, separated by white
     *  space (3.9). A pair of another form, and a register of two pairs, are
     *  errors of the form (5.1); a part outside the transformations of the
     *  tune is an error of the structure. */
    private static Map<Register, Integer> pairs(String cell) {
        Map<Register, Integer> out = new EnumMap<>(Register.class);
        List<String> pairs = split(cell);
        if (pairs.isEmpty()) {
            throw new IllegalArgumentException("mapping is \"" + cell + "\", and this form"
                    + " requires pairs rN:k");
        }
        for (String pair : pairs) {
            int colon = pair.indexOf(':');
            Register register = colon < 0 ? null : register(pair.substring(0, colon));
            Integer part = null;
            try {
                part = whole(pair.substring(colon + 1));
            } catch (NumberFormatException wrong) {
                // the line of a pair other than rN:k, below
            }
            if (register == null || part == null) {
                throw new IllegalArgumentException("mapping is \"" + cell + "\", and this"
                        + " form requires pairs rN:k");
            }
            if (out.containsKey(register)) {
                throw new IllegalArgumentException("mapping is \"" + cell + "\", and it sets "
                        + Json.name(register) + " twice");
            }
            out.put(register, part);
        }
        return out;
    }

    /** A cell of a field that is set or clear in a file of version 13 to 15:
     *  1 where it is set, and empty where it is clear (3.9). */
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
     * Reads a mapping cell of a file of version 7 to 12 by splitting at
     * white space and requiring whole numbers. A single 0 is the mapping
     * of no parts, the identity for every value. Otherwise, reject all-zero
     * lists, then verify each part number against the transformations of
     * the file (csv.md 3.10).
     */
    private static List<Integer> mapping(String cell, int at,
                                         List<Transformation> transformations) {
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
                return List.of();
            }
            throw new IllegalArgumentException("mapping is \"" + cell + "\", and a mapping"
                    + " of the identity in every part is 0");
        }
        List<Integer> parts = new ArrayList<>();
        for (int number : numbers) {
            parts.add(Json.part(number, at, transformations));
        }
        return List.copyOf(parts);
    }

    /** The register a form calls {@code named}, {@code r0} to {@code r13},
     *  or null for another text. */
    private static @Nullable Register register(String named) {
        for (Register register : Register.values()) {
            if (Json.name(register).equals(named)) {
                return register;
            }
        }
        return null;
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
        for (String read : text.split("\n", -1)) {
            String line = read.endsWith("\r") ? read.substring(0, read.length() - 1) : read;
            if (unfilled(line).isEmpty() && (naming != null || !rowOfEmptyCells(here, line))) {
                continue;
            }
            if (line.startsWith("###")) {
                if (naming != null) {
                    throw new IllegalArgumentException(unnamed(naming));
                }
                String name = trimmed(unfilled(line.substring(3)));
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

    /** {@code said} without the commas and the white space at its end: a
     *  spreadsheet fills each line with commas to the length of the
     *  longest (csv.md 1.3, 1.4). */
    private static String unfilled(String said) {
        int to = said.length();
        while (to > 0 && (said.charAt(to - 1) == ',' || white(said.charAt(to - 1)))) {
            to--;
        }
        return said.substring(0, to);
    }

    /** Whether {@code line}, of commas and white space alone, is the row of
     *  the table open: the one row of a source or of a transformation,
     *  whose every cell may be empty (csv.md 2.1). */
    private static boolean rowOfEmptyCells(@Nullable Block here, String line) {
        return here != null && here.rows().isEmpty() && line.indexOf(',') >= 0
                && (here.name().equals("source") || here.name().equals("transformation"));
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
