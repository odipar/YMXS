package org.ymxs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Detune;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Scale;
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
 * Reads and writes a tune as CSV, for a spreadsheet (doc/csv.md).
 * {@link Text} does the same for JSON, and both have the same content.
 *
 * <p>A file consists of blocks. A line that begins with {@code ###} is the
 * name of a block, the next line has the names of its columns, and each line
 * after that is a row.
 *
 * <pre>
 *   ### tune
 *   title,composer,writer,rate,rows,repeat
 *   Circus Attractions #2,Mad Max,ym-to-ymxs,50,4,0
 * </pre>
 *
 * <p>The place of a block decides what it belongs to. The blocks after a
 * {@code tune} block are part of that tune, a value block has the rows of the
 * source before it, an entry block the entries of the transformation before
 * it, and a step block those of the detune before it.
 *
 * <p>An empty cell leaves its register or field as it is. A mapping is
 * written as pairs {@code rN:k}, transformation k for register N, with spaces
 * between them. After these {@code level:k} is the level part and
 * {@code shape:k} the shape part.
 */
public final class Csv {

    /** The beginning of a line with the name of a block. */
    public static final String TABLE = "### ";

    /** The {@code target} cell of a tone scale, and of a buzzer scale
     *  (3.13). */
    private static final String TONE = "tone";
    private static final String BUZZER = "buzzer";

    private Csv() {
    }

    // ---------------------------------------------------------------- out

    /** The text of {@code multi}. */
    public static String write(Multi multi) {
        StringBuilder out = new StringBuilder();
        table(out, "multi", "format", "version", "tunes");
        row(out, Json.FORMAT, Json.version(multi), multi.tunes().size());
        for (Tune tune : multi.tunes()) {
            tune(out, tune);
        }
        return out.toString();
    }

    /** Writes the blocks of one tune. */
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
            // the number keeps an empty line, and one that begins with ###, a
            // row after a spreadsheet has saved the file (2.1, 3.4)
            table(out, "comments", "row", "line");
            String[] lines = tune.comments().split("\n", -1);
            for (int line = 0; line < lines.length; line++) {
                row(out, line, lines[line]);
            }
        }

        for (Source source : tune.sources()) {
            table(out, "source", "name", "repeat");
            row(out, source.name(), repeat(source.table()));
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

        // 3.13 to 3.15: one block has the scales of the tune, and a detune is
        // two blocks, as a transformation is
        if (tune.toneScale().isPresent() || tune.buzzerScale().isPresent()) {
            table(out, "scale", "target", "period", "octave");
            tune.toneScale().ifPresent(scale -> row(out, TONE, scale.period(),
                    scale.octave()));
            tune.buzzerScale().ifPresent(scale -> row(out, BUZZER, scale.period(),
                    scale.octave()));
        }
        for (Detune detune : tune.detunes()) {
            table(out, "detune", "name");
            row(out, detune.name());
            table(out, "step", "level", "step");
            List<Integer> entries = detune.entries();
            for (int level = 0; level < entries.size(); level++) {
                row(out, level, entries.get(level));
            }
        }

        List<Row> rows = Tunes.rows(tune);
        // a voice has a sync column where some row syncs it, and a length
        // column where some row sets its length (3.7)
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

    /** The timer columns that a block has only where some row has a value in
     *  it (3.9). */
    private static final List<String> WHERE_USED = List.of("note", "detune", "claimRestore");

    /** Writes the block of one timer, unless no row uses it. It has the
     *  columns of {@link Json#COLUMNS}, without the unused ones of
     *  {@link #WHERE_USED} (6.2, 6.3). */
    private static void timer(StringBuilder out, Timer timer, List<Row> rows) {
        boolean any = false;
        boolean[] used = new boolean[Json.COLUMNS.size()];
        for (Row row : rows) {
            if (acts(row, timer)) {
                any = true;
                List<Object> cells = cells(row, timer);
                for (int column = 0; column < used.length; column++) {
                    used[column] = used[column] || !cells.get(column).equals("");
                }
            }
        }
        if (!any) {
            return;
        }
        List<Object> named = new ArrayList<>(List.of("timer" + timer.name(), "row"));
        List<Integer> columns = new ArrayList<>();
        for (int column = 0; column < used.length; column++) {
            String name = Json.COLUMNS.get(column);
            if (used[column] || !WHERE_USED.contains(name)) {
                named.add(name);
                columns.add(column);
            }
        }
        table(out, named.toArray());
        for (int line = 0; line < rows.size(); line++) {
            if (acts(rows.get(line), timer)) {
                List<Object> cells = cells(rows.get(line), timer);
                List<Object> said = new ArrayList<>(List.of((Object) line));
                for (int column : columns) {
                    said.add(cells.get(column));
                }
                row(out, said.toArray());
            }
        }
    }

    /** The cells of one row on a timer, in the order of {@link Json#COLUMNS}.
     *  A cell is empty where JSON has -1 (6.3). */
    private static List<Object> cells(Row row, Timer timer) {
        List<Object> cells = new ArrayList<>(Collections.nCopies(Json.COLUMNS.size(), ""));
        int claimRestore = Json.claimRestore(row, timer);
        if (claimRestore != Json.NONE) {
            cells.set(Json.CLAIM_RESTORE, claimRestore);
        }
        Operation effect = row.operations().get(timer);
        if (effect == null) {
            return cells;
        }
        Change change;
        switch (effect) {
            case Start start -> {
                cells.set(0, start.source());
                start.target().ifPresent(target -> cells.set(1, Tunes.number(target)));
                cells.set(6, flag(start.deferred()));
                change = start.change();
            }
            case Change one -> change = one;
            case Stop ignored -> {
                cells.set(12, flag(true));
                return cells;
            }
        }
        change.prescaler().ifPresent(prescaler -> cells.set(2, Chip.divides(prescaler)));
        change.count().ifPresent(count -> cells.set(3, count));
        cells.set(4, flag(change.timerReset()));
        cells.set(5, flag(change.placeReset()));
        cells.set(7, mapping(change));
        change.cut().ifPresent(cut -> {
            cells.set(8, cut.first());
            cells.set(9, cut.last());
        });
        change.note().ifPresent(note -> cells.set(10, note));
        change.detune().ifPresent(detune -> cells.set(11, detune));
        return cells;
    }

    /** Whether the row has an operation, a claim or a restore on the timer,
     *  and so a line in its block. */
    private static boolean acts(Row row, Timer timer) {
        return row.operations().containsKey(timer) || row.claims().contains(timer)
                || row.restores().contains(timer);
    }

    /** 1 for a flag that is set, and otherwise an empty cell (6.3). */
    private static String flag(boolean set) {
        return set ? "1" : "";
    }

    /** The cell of the mapping of a change: {@code rN:k} for each register it
     *  lists, then the level part and the shape part, with a space between
     *  them (3.10). */
    private static String mapping(Change change) {
        List<String> pairs = new ArrayList<>();
        for (Map.Entry<Register, Integer> one : Tunes.ordered(change.mapping()).entrySet()) {
            pairs.add(Json.name(one.getKey()) + ":" + one.getValue());
        }
        change.levelPart().ifPresent(part -> pairs.add(Json.LEVEL + ":" + part));
        change.shapePart().ifPresent(part -> pairs.add(Json.SHAPE + ":" + part));
        return String.join(" ", pairs);
    }

    /** Writes an empty line, the name of a block and the names of its
     *  columns. */
    private static void table(StringBuilder out, Object... named) {
        if (out.length() > 0) {
            out.append('\n');
        }
        out.append(TABLE.strip()).append(' ').append(named[0]).append('\n');
        row(out, Arrays.copyOfRange(named, 1, named.length));
    }

    /** Writes one row. A cell is quoted where it has a comma or a quote,
     *  starts with {@code #}, or starts or ends with white space. A row with
     *  one empty cell is written as {@code ""}, since a reader skips an empty
     *  line (2.1, 2.5). */
    private static void row(StringBuilder out, Object... cells) {
        for (int at = 0; at < cells.length; at++) {
            out.append(at > 0 ? "," : "").append(cell(String.valueOf(cells[at])));
        }
        if (cells.length == 1 && String.valueOf(cells[0]).isEmpty()) {
            out.append("\"\"");
        }
        out.append('\n');
    }

    /** The text as a cell. A line feed or a carriage return in it is an error
     *  (5.4). */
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

    /** A block: its name, the names of its columns, and its rows. */
    private record Block(String name, List<String> columns, List<List<String>> rows) {

        /** The cell of a row in the column {@code named}, or an empty text
         *  where the block has no such column. */
        String of(List<String> row, String named) {
            int at = columns.indexOf(named);
            return at < 0 || at >= row.size() ? "" : row.get(at);
        }
    }

    /** The multi in {@code text}.
     *
     *  @throws IllegalArgumentException where the text does not follow
     *      csv.md, or a tune in it has an error */
    public static Multi read(String text) {
        List<Block> sections = sections(Text.unmarked(text));
        // Excel separates the cells with the list separator of the system, a
        // semicolon in many regions. The heading then ends with semicolons
        // too (csv.md 2.3)
        if (!sections.isEmpty() && sections.get(0).name().startsWith("multi")
                && sections.get(0).columns().get(0).indexOf(';') >= 0) {
            throw new IllegalArgumentException("the separator is \";\", and this reads \",\"");
        }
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

    /** One source. A row has one value in the column {@code value}, or two or
     *  three in {@code value1} to {@code value3} (3.6). In version 3 it can
     *  have only one (json.md 2.4). */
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

    /** One tune: {@code told} is its {@code tune} block, and {@code mine} the
     *  blocks after it. */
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
        Map<String, Scale> scales = new HashMap<>();
        List<String> detuned = new ArrayList<>();
        List<List<Integer>> levels = new ArrayList<>();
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
                        // the first value is in the column value, or in
                        // value1 where value is empty (3.6)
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
                // up to version 6 a block of this name is unknown, as any
                // other name (3.10, 4.1 step 5)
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
                // and before version 16 so is a block of one of these names
                case "scale" -> {
                    if (version < Json.PITCHES) {
                        throw absent(number, block);
                    }
                    for (List<String> line : block.rows()) {
                        String target = block.of(line, "target");
                        if (!target.equals(TONE) && !target.equals(BUZZER)) {
                            throw new IllegalArgumentException("target is \"" + target
                                    + "\", and this form requires tone or buzzer");
                        }
                        if (scales.containsKey(target)) {
                            throw new IllegalArgumentException("tune " + number + " sets the "
                                    + target + " scale twice");
                        }
                        int period = number(block.of(line, "period"), "period");
                        scales.put(target, new Scale(period,
                                number(block.of(line, "octave"), "octave")));
                    }
                }
                case "detune" -> {
                    if (version < Json.PITCHES) {
                        throw absent(number, block);
                    }
                    if (block.rows().size() != 1) {
                        throw new IllegalArgumentException("tune " + number + " opens a"
                                + " detune with " + block.rows().size() + " rows, and"
                                + " one row opens it");
                    }
                    detuned.add(block.of(block.rows().get(0), "name"));
                    levels.add(new ArrayList<>());
                }
                case "step" -> {
                    if (version < Json.PITCHES) {
                        throw absent(number, block);
                    }
                    if (levels.isEmpty()) {
                        throw new IllegalArgumentException("tune " + number + " opens steps"
                                + " before any detune");
                    }
                    List<Integer> last = levels.get(levels.size() - 1);
                    for (List<String> line : block.rows()) {
                        last.add(number(block.of(line, "step"), "step"));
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
                            // 3.8: a number is the length the row sets; in
                            // version 12 every row has the length of each
                            // voice, and 1 is the default
                            String stepsCell = block.of(line, steps(voice));
                            if (!stepsCell.isEmpty()) {
                                int length = number(stepsCell, steps(voice));
                                if (length == 1 && version < Json.CHANGE) {
                                    lengths.get(at).remove(voice);
                                } else {
                                    lengths.get(at).put(voice, length);
                                }
                            }
                            // 3.10: an even sync, in version 11, is a sync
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
        List<Detune> detunes = new ArrayList<>();
        for (int at = 0; at < detuned.size(); at++) {
            detunes.add(new Detune(detuned.get(at), levels.get(at)));
        }
        for (Block block : acts) {
            Timer timer = timer(block.name(), number);
            // 3.10: only version 14 has claim and restore, only later ones
            // claimRestore, and only versions from 16 note and detune
            String wrong = Json.columnError(block.columns()::contains, timer, version);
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
                new Table<>(rows, repeat), author, comments,
                Optional.ofNullable(scales.get(TONE)),
                Optional.ofNullable(scales.get(BUZZER)), detunes);
    }

    /** The error of a block with an unknown name in tune {@code number} (4.1
     *  step 5). */
    private static IllegalArgumentException absent(int number, Block block) {
        return new IllegalArgumentException("tune " + number + " opens a \"" + TABLE
                + block.name() + "\" table, which this form does not have");
    }

    /** The timer of a block with this name. */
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

    /** The operation of one row on a timer in a file up to version 12 (5.1).
     *  {@link Version12} makes the current operation of it (json.md 2.4). */
    private static Shape effect(Block acts, List<String> one, List<Source> sources,
            List<Transformation> transformations, int at, int version) {
        int shape = number(acts.of(one, "shape"), "shape");
        return switch (shape) {
            case Json.START -> {
                int number = number(acts.of(one, "source"), "source");
                // from version 9 a source of 0 is copy from frame (3.10,
                // SPEC.md 3.8)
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
     * The operation of one row on a timer in a file from version 13, or null
     * where the line has none (3.9). The cells are read and checked first, in
     * the order of {@link Json#COLUMNS}, and then the row as a whole, by the
     * rules of json.md 6.4. A claim or a restore goes to {@code claims} and
     * {@code restores}. Where a row has two lines the last one counts. A
     * source or transformation that the tune does not have is found later,
     * with the tune (SPEC.md 1.11).
     */
    private static @Nullable Operation operation(Block acts, List<String> one, int at,
            Timer timer, int version, Set<Timer> claims, Set<Timer> restores) {
        String said = acts.of(one, "source");
        int source = said.isEmpty() ? Json.NONE : number(said, "source");
        String targetCell = acts.of(one, "target");
        @Nullable Target target = targetCell.isEmpty() ? null
                : Json.target(number(targetCell, "target"), version);
        String divides = acts.of(one, "prescaler");
        Optional<Prescaler> prescaler = divides.isEmpty() ? Optional.empty()
                : Optional.of(Chip.prescaler(number(divides, "prescaler")));
        OptionalInt count = optional(acts.of(one, "count"), "count");
        boolean timerReset = set(acts, one, "timerReset", at, timer);
        boolean placeReset = set(acts, one, "placeReset", at, timer);
        boolean deferred = set(acts, one, "deferred", at, timer);
        String mapped = acts.of(one, "mapping");
        Map<String, Integer> parts = mapped.isEmpty() ? Map.of() : pairs(mapped, version);
        Map<Register, Integer> mapping = new EnumMap<>(Register.class);
        for (Register register : Register.values()) {
            Integer part = parts.get(Json.name(register));
            if (part != null) {
                mapping.put(register, part);
            }
        }
        String first = acts.of(one, "first");
        int from = first.isEmpty() ? Json.NONE : number(first, "first");
        String last = acts.of(one, "last");
        int to = last.isEmpty() ? Json.NONE : number(last, "last");
        OptionalInt note = optional(acts.of(one, "note"), "note");
        OptionalInt detune = optional(acts.of(one, "detune"), "detune");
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
                !first.isEmpty(), !last.isEmpty(), note.isPresent(), detune.isPresent());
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
                note, detune, part(parts, Json.LEVEL), part(parts, Json.SHAPE), timerReset,
                placeReset);
        if (said.isEmpty()) {
            return change;
        }
        return new Start(source, Optional.ofNullable(target), deferred, change);
    }

    /** The parts in a cell by their names, from version 13: pairs {@code rN:k}
     *  with white space between them, N from 0 to 13, and from version 17
     *  {@code level:k} and {@code shape:k} too (3.10). Another text, or a name
     *  with two pairs, is an error (5.1). A transformation that the tune does
     *  not have is found later, with the tune. */
    private static Map<String, Integer> pairs(String cell, int version) {
        Map<String, Integer> out = new HashMap<>();
        List<String> pairs = split(cell);
        if (pairs.isEmpty()) {
            throw unpaired(cell, version);
        }
        for (String pair : pairs) {
            int colon = pair.indexOf(':');
            String named = colon < 0 ? "" : pair.substring(0, colon);
            boolean known = register(named) != null || version >= Json.PITCH_PARTS
                    && List.of(Json.LEVEL, Json.SHAPE).contains(named);
            Integer part = null;
            try {
                part = whole(pair.substring(colon + 1));
            } catch (NumberFormatException wrong) {
                // the error is the same as for any other wrong pair, below
            }
            if (!known || part == null) {
                throw unpaired(cell, version);
            }
            if (out.containsKey(named)) {
                throw new IllegalArgumentException("mapping is \"" + cell + "\", and it sets "
                        + named + " twice");
            }
            out.put(named, part);
        }
        return out;
    }

    /** The error of a cell with a wrong pair, or without a pair (5.1). */
    private static IllegalArgumentException unpaired(String cell, int version) {
        return new IllegalArgumentException("mapping is \"" + cell + "\", and this form"
                + " requires pairs rN:k"
                + (version < Json.PITCH_PARTS ? "" : ", level:k or shape:k"));
    }

    /** The part with this name, which is empty where the cell does not set
     *  it. */
    private static OptionalInt part(Map<String, Integer> parts, String named) {
        Integer part = parts.get(named);
        return part == null ? OptionalInt.empty() : OptionalInt.of(part);
    }

    /** Whether a flag is set, from version 13: 1, or an empty cell (3.10). */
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

    /** The first and last row of a cut, up to version 12. Rows outside the
     *  source are found later, with the tune (5.3). */
    private static Cut cut(Block acts, List<String> one) {
        int first = number(acts.of(one, "first"), "first");
        return new Cut(first, number(acts.of(one, "last"), "last"));
    }

    /** The name of the column with the syncs of a voice, {@code syncA} to
     *  {@code syncC} (3.7). */
    static String name(Voice voice) {
        return "sync" + voice.name();
    }

    /** The name of the column with the sync lengths of a voice,
     *  {@code syncStepsA} to {@code syncStepsC} (3.7). */
    static String steps(Voice voice) {
        return "syncSteps" + voice.name();
    }

    /** The name of the column with the even syncs of a voice in version 11,
     *  {@code evenSyncA} to {@code evenSyncC} (3.10). */
    static String even(Voice voice) {
        return "evenSync" + voice.name();
    }

    /** The error of a {@code shape} that this version does not have. */
    private static IllegalArgumentException shape(int at, int shape, int version) {
        return new IllegalArgumentException("row " + at + " sets shape " + shape
                + " of an effect, and a shape is " + Json.START + ", " + Json.RETUNE
                + Json.shapes(version));
    }

    /**
     * The mapping in a cell of a file of version 7 to 12: numbers with white
     * space between them, or a single 0 for the identity in every part. A
     * list with only zeros is an error, as it must be written as 0 (3.10).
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

    /** The register with this name, {@code r0} to {@code r13}, or null for
     *  another text. */
    private static @Nullable Register register(String named) {
        for (Register register : Register.values()) {
            if (Json.name(register).equals(named)) {
                return register;
            }
        }
        return null;
    }

    /** The parts of a cell between its white space. */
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

    /** A whole number of 32 bits, with an optional {@code +} or {@code -}.
     *  White space around it is ignored (1.7).
     *
     *  @throws NumberFormatException where {@code said} is no such number */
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

    /** Whether {@code c} is white space, as Unicode defines it (1.3). */
    static boolean white(int c) {
        return c >= 0x09 && c <= 0x0D || c == 0x20 || c == 0x85 || c == 0xA0 || c == 0x1680
                || c >= 0x2000 && c <= 0x200A || c == 0x2028 || c == 0x2029 || c == 0x202F
                || c == 0x205F || c == 0x3000;
    }

    /** The text without the white space at its beginning and end. */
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

    /** Whether a flag is set, up to version 12: 1 sets it, and any other
     *  whole number is clear (3.10). */
    private static boolean flag(String said) {
        return number(said, "true or false") == 1;
    }

    private static OptionalInt maybe(String said) {
        return optional(said, "repeat");
    }

    /** The whole number in a cell, or an empty value for an empty cell. */
    private static OptionalInt optional(String said, String what) {
        return said.isEmpty() ? OptionalInt.empty() : OptionalInt.of(number(said, what));
    }

    /** The blocks of the text, in order. */
    private static List<Block> sections(String text) {
        List<Block> out = new ArrayList<>();
        Block here = null;
        // The name of a block whose column names are still to come.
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

    /** The line without the commas and white space at its end. A spreadsheet
     *  adds commas to make every line as long as the longest (1.3, 1.4). */
    private static String unfilled(String said) {
        int to = said.length();
        while (to > 0 && (said.charAt(to - 1) == ',' || white(said.charAt(to - 1)))) {
            to--;
        }
        return said.substring(0, to);
    }

    /** Whether a line of only commas and white space is a row. It is the
     *  first row of a source, a transformation or a detune, since every cell
     *  of such a row can be empty (2.1). Elsewhere the line is skipped. */
    private static boolean rowOfEmptyCells(@Nullable Block here, String line) {
        return here != null && here.rows().isEmpty() && line.indexOf(',') >= 0
                && List.of("source", "transformation", "detune").contains(here.name());
    }

    /** The error of a block that ends after its name. */
    private static String unnamed(String name) {
        return "the \"" + TABLE + name + "\" table names no columns: the line after the"
                + " name is the column names";
    }

    /** The cells of a line. Within a quoted cell, two quotes are one quote. */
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
