package org.ymxs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;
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
 * Converts a tune to a JSON tree and back (doc/json.md). {@link Text}
 * converts that tree to text and back, with a JSON library.
 *
 * <p>A tune is written in columns. A register has one column, and a timer has
 * one for each field. A column has a value for each row, or {@link #NONE}
 * where the row leaves the field alone. In the file a run of n such cells is
 * the one number -n (1.9).
 *
 * <p>Each timer has an object, {@code timerA} to {@code timerD}, if a row
 * uses it. Within it only the columns that a row sets are written.
 * {@code mapping} is an object with a column for each register.
 *
 * <p>Sources and transformations have numbers from 1, in the order of the
 * file. Source 0 is copy from frame, and transformation 0 the identity. Names
 * are for the reports of the tools.
 */
public final class Json {

    /** The value of the {@code format} key. */
    public static final String FORMAT = "ymxs";

    /** The version that is written. */
    public static final int VERSION = 15;

    /** From this version a timer has one column {@code claimRestore} (6.1).
     *  Each constant from here to {@link #SEVERAL} is the version in which
     *  something changed. Reading a file of another version is described in
     *  2.4. */
    public static final int ONE_COLUMN = 15;

    /** The only version with the columns {@code claim} and {@code restore}.
     *  Earlier versions cannot claim a timer (6.1). */
    public static final int CLAIMS = 14;

    /** From this version an operation is a start, a change or a stop, with a
     *  column for each field. An earlier file has a {@code shape} column and
     *  five kinds of operation, which {@link Version12} converts. Also from
     *  this version a voice keeps its sync length (5.5), and there are the
     *  targets {@code syncVoiceA} to {@code syncVoiceC}, 28 to 30. */
    public static final int CHANGE = 13;

    /** From this version a row can set sync lengths, in {@code syncSteps}. */
    public static final int STEPS = 12;

    /** The only version with {@code evenSyncs}, where a voice has a sync
     *  length of 1 or 2. */
    public static final int EVEN = 11;

    /** From this version a row can sync a voice, and there are the targets
     *  {@code syncToneA} to {@code syncToneC}, 25 to 27. */
    public static final int SYNC = 10;

    /** From this version a start can select source 0, copy from frame. */
    public static final int FRAME = 9;

    /** From this version a start can have a cut. In an earlier file every
     *  start plays its whole source. */
    public static final int CUT = 8;

    /** From this version there are transformations. In an earlier file every
     *  value is written as it is. */
    public static final int MAPPED = 7;

    /** From this version a start can be deferred. */
    public static final int DEFERRED = 5;

    /** From this version a source can have two or three values a row, and a
     *  target as many registers. Earlier files have only the targets 0 to 13.
     */
    public static final int SEVERAL = 4;

    /** The oldest version that can be read (2.4). */
    public static final int OLDEST = 3;

    /** The versions that can be read, as text for a message. */
    static final String READS = reads();

    private static String reads() {
        StringBuilder said = new StringBuilder();
        for (int version = OLDEST; version < VERSION; version++) {
            said.append(version).append(", ");
        }
        said.setLength(said.length() - 2);
        return said + " or " + VERSION;
    }

    private static final JsonNodeFactory MAKE = JsonNodeFactory.instance;

    private Json() {
    }

    // ---------------------------------------------------------------- out

    /** {@code multi} as a JSON tree. */
    public static JsonNode of(Multi multi) {
        ObjectNode out = MAKE.objectNode();
        out.put("format", FORMAT);
        out.put("version", VERSION);
        ArrayNode tunes = out.putArray("tunes");
        for (Tune tune : multi.tunes()) {
            tunes.add(of(tune));
        }
        return out;
    }

    /** The value of a cell where the row leaves the field alone. No register
     *  and no field of an effect has this value. */
    public static final int NONE = -1;

    /** The values of the {@code shape} column, up to version 12. */
    public static final int START = 0;
    public static final int RETUNE = 1;
    public static final int STOP = 2;
    public static final int REMAP = 3;
    public static final int RECUT = 4;

    /** One tune as a JSON tree. */
    public static ObjectNode of(Tune tune) {
        ObjectNode out = MAKE.objectNode();
        out.put("title", tune.title());
        if (!tune.author().isEmpty()) {
            out.put("author", tune.author());
        }
        out.put("composer", tune.composer());
        out.put("writer", tune.writer());
        if (!tune.comments().isEmpty()) {
            out.put("comments", tune.comments());
        }
        out.put("rate", tune.rate());
        out.put("rows", Tunes.size(tune.table()));
        put(out, "repeat", tune.table().repeat());
        ArrayNode written = out.putArray("sources");
        for (Source source : tune.sources()) {
            ObjectNode one = written.addObject();
            one.put("name", source.name());
            put(one, "repeat", source.table().repeat());
            // 4.1: a row of one value is a number, and a row of more an array
            ArrayNode values = one.putArray("values");
            for (List<Integer> row : source.table().rows()) {
                if (row.size() == 1) {
                    values.add(row.get(0));
                    continue;
                }
                ArrayNode of = values.addArray();
                for (int value : row) {
                    of.add(value);
                }
            }
        }
        // in the order of their numbers (3.7, SPEC.md 1.9)
        ArrayNode mapped = out.putArray("transformations");
        for (Transformation transformation : tune.transformations()) {
            ObjectNode one = mapped.addObject();
            one.put("name", transformation.name());
            ArrayNode entries = one.putArray("entries");
            for (int entry : transformation.entries()) {
                entries.add(entry);
            }
        }
        List<Row> rows = Tunes.rows(tune);
        ObjectNode sets = out.putObject("registers");
        for (Register register : Register.values()) {
            column(sets, name(register), rows, row -> row.registers().get(register));
        }
        ObjectNode syncs = MAKE.objectNode();
        ObjectNode steps = MAKE.objectNode();
        for (Voice voice : Voice.values()) {
            voices(syncs, voice, rows);
            column(steps, name(voice), rows, row -> row.syncSteps().get(voice));
        }
        if (!syncs.isEmpty()) {
            out.set("syncs", syncs);
        }
        if (!steps.isEmpty()) {
            out.set("syncSteps", steps);
        }
        for (Timer timer : Timer.values()) {
            timer(out, timer, rows);
        }
        return out;
    }

    /** Writes the syncs of one voice: 1 for a row that syncs it, and
     *  otherwise 0. The column is left out where no row syncs the voice
     *  (5.4). */
    private static void voices(ObjectNode out, Voice voice, List<Row> rows) {
        ArrayNode values = MAKE.arrayNode();
        boolean any = false;
        for (Row row : rows) {
            boolean synced = row.syncs().contains(voice);
            values.add(synced ? 1 : 0);
            any = any || synced;
        }
        if (any) {
            out.set(name(voice), values);
        }
    }

    /** The key of a voice: {@code a}, {@code b} or {@code c} (5.4). */
    public static String name(Voice voice) {
        return voice.name().toLowerCase(Locale.ROOT);
    }

    /** Reads one value of the column of a voice. */
    private interface Cell {
        void read(Voice voice, int at, int value);
    }

    /** Reads the object {@code key}, with a column for each voice: syncs,
     *  sync lengths or even syncs (2.4, 5.4, 5.5). Each cell goes to
     *  {@code cell}, which checks it. {@code has} is whether this version of
     *  the file can have the object, {@code noun} its contents as text for a
     *  message, and {@code runs} whether a negative number is a run (1.9). */
    private static void voices(JsonNode tree, String key, int count, int version,
            boolean has, String noun, boolean runs, Cell cell) {
        JsonNode object = tree.get(key);
        if (object == null) {
            return;
        }
        if (!has) {
            throw new IllegalArgumentException(key + ", and version " + version + " has no "
                    + noun);
        }
        if (!object.isObject()) {
            throw new IllegalArgumentException(key + " is " + kind(object)
                    + ", and this form requires a column a voice");
        }
        for (Voice voice : Voice.values()) {
            JsonNode column = object.get(name(voice));
            if (column == null) {
                continue;
            }
            List<JsonNode> cells = cells(column, count, key + " " + name(voice), runs);
            for (int at = 0; at < count; at++) {
                cell.read(voice, at, whole(cells.get(at), key + " " + name(voice)
                        + " at row " + at + " is " + cells.get(at)));
            }
        }
    }

    /** Reads a 0 or 1, and returns whether it is 1 (5.4). {@code one} is the
     *  name of the value in the error. */
    private static boolean binary(String key, Voice voice, int at, int value, String one) {
        if (value != 0 && value != 1) {
            throw new IllegalArgumentException(key + " " + name(voice) + " at row " + at
                    + " is " + value + ", and " + one + " is 0 or 1");
        }
        return value == 1;
    }

    /** Reads the value of a column from a row, or null where the row does not
     *  set it. */
    private interface Valued {
        @Nullable Integer of(Row row);
    }

    /** Writes one column, unless no row has a value for it (1.9, 5.2, 5.5,
     *  6.7). */
    private static void column(ObjectNode out, String named, List<Row> rows,
                               Valued valued) {
        List<Integer> cells = new ArrayList<>();
        boolean any = false;
        for (Row row : rows) {
            Integer value = valued.of(row);
            cells.add(value == null ? NONE : value);
            any = any || value != null;
        }
        if (any) {
            out.set(named, runs(cells));
        }
    }

    /** The numbers in the file for a column of cells: a run of n cells
     *  {@link #NONE} is the one number -n. A run is always written as long as
     *  it can be, so a column has only one encoding (1.9). */
    private static ArrayNode runs(List<Integer> cells) {
        ArrayNode out = MAKE.arrayNode();
        int run = 0;
        for (int cell : cells) {
            if (cell == NONE) {
                run++;
                continue;
            }
            if (run > 0) {
                out.add(-run);
                run = 0;
            }
            out.add(cell);
        }
        if (run > 0) {
            out.add(-run);
        }
        return out;
    }

    /** The columns of a timer object, in the order in which they are written
     *  and read (6.1). */
    static final List<String> COLUMNS = List.of("source", "target", "prescaler", "count",
            "timerReset", "placeReset", "deferred", "mapping", "first", "last", "stop",
            "claimRestore");

    /** The index of {@code claimRestore} in {@link #COLUMNS}. */
    static final int CLAIM_RESTORE = COLUMNS.indexOf("claimRestore");

    /** The index of {@code mapping} in {@link #COLUMNS}. */
    private static final int MAPPING = COLUMNS.indexOf("mapping");

    /** Writes the object of one timer, unless no row uses the timer. Only the
     *  columns that some row sets are written (6.1), and {@code mapping} only
     *  has the registers that some row sets (6.7). */
    private static void timer(ObjectNode out, Timer timer, List<Row> rows) {
        boolean any = false;
        for (Row row : rows) {
            if (row.operations().containsKey(timer) || row.claims().contains(timer)
                    || row.restores().contains(timer)) {
                any = true;
                break;
            }
        }
        if (!any) {
            return;
        }
        List<List<Integer>> columns = new ArrayList<>();
        boolean[] set = new boolean[COLUMNS.size()];
        for (int column = 0; column < COLUMNS.size(); column++) {
            columns.add(new ArrayList<>());
        }
        for (Row row : rows) {
            Operation effect = row.operations().get(timer);
            List<Integer> cells = effect == null ? cells() : cells(effect);
            cells.set(CLAIM_RESTORE, claimRestore(row, timer));
            for (int column = 0; column < COLUMNS.size(); column++) {
                columns.get(column).add(cells.get(column));
                set[column] = set[column] || cells.get(column) != NONE;
            }
        }
        ObjectNode parts = MAKE.objectNode();
        for (Register register : Register.values()) {
            column(parts, name(register), rows, row -> {
                Operation effect = row.operations().get(timer);
                return effect == null ? null : Tunes.mapping(effect).get(register);
            });
        }
        ObjectNode into = out.putObject("timer" + timer.name());
        for (int column = 0; column < COLUMNS.size(); column++) {
            if (column == MAPPING) {
                if (!parts.isEmpty()) {
                    into.set(COLUMNS.get(column), parts);
                }
            } else if (set[column]) {
                into.set(COLUMNS.get(column), runs(columns.get(column)));
            }
        }
    }

    /** The cells of a row that leaves the timer alone. */
    private static List<Integer> cells() {
        List<Integer> out = new ArrayList<>();
        for (int column = 0; column < COLUMNS.size(); column++) {
            out.add(NONE);
        }
        return out;
    }

    /** The cells of one operation, in the order of {@link #COLUMNS} (6.2).
     *  The mapping is written elsewhere, as an object. */
    private static List<Integer> cells(Operation effect) {
        List<Integer> out = cells();
        Change change;
        switch (effect) {
            case Start start -> {
                out.set(0, start.source());
                start.target().ifPresent(target -> out.set(1, Tunes.number(target)));
                out.set(6, flag(start.deferred()));
                change = start.change();
            }
            case Change one -> change = one;
            case Stop ignored -> {
                out.set(10, flag(true));
                return out;
            }
        }
        change.prescaler().ifPresent(prescaler -> out.set(2, Chip.divides(prescaler)));
        change.count().ifPresent(count -> out.set(3, count));
        out.set(4, flag(change.timerReset()));
        out.set(5, flag(change.placeReset()));
        change.cut().ifPresent(cut -> {
            out.set(8, cut.first());
            out.set(9, cut.last());
        });
        return out;
    }

    /** 1 for a flag that is set, and otherwise {@link #NONE}. */
    private static int flag(boolean set) {
        return set ? 1 : NONE;
    }

    /** 1 where the row claims the timer, 2 where it restores it, 3 for both,
     *  and {@link #NONE} for neither (6.1). The CSV writer uses it too. */
    static int claimRestore(Row row, Timer timer) {
        int cell = (row.claims().contains(timer) ? 1 : 0)
                + (row.restores().contains(timer) ? 2 : 0);
        return cell == 0 ? NONE : cell;
    }

    /** The error of a claim or restore column that this version of the file
     *  cannot have, or null (2.4). {@code has} tells whether the timer has a
     *  column. The CSV reader uses it too. */
    static @Nullable String claimError(Predicate<String> has, Timer timer, int version) {
        for (String column : List.of("claim", "restore")) {
            if (version != CLAIMS && has.test(column)) {
                return "timer" + timer.name() + " " + column + ", and version " + version
                        + (version < CLAIMS ? " has no " + column + "s" : " has claimRestore");
            }
        }
        if (version < ONE_COLUMN && has.test("claimRestore")) {
            return "timer" + timer.name() + " claimRestore, and version " + version
                    + (version < CLAIMS ? " has no claims" : " has claim and restore");
        }
        return null;
    }

    // ----------------------------------------------------------------- in

    /** The multi in {@code tree}.
     *
     *  @throws IllegalArgumentException where the tree does not follow
     *      json.md, or a tune in it has an error */
    public static Multi multi(JsonNode tree) {
        String format = text(tree, "format");
        if (!format.equals(FORMAT)) {
            throw new IllegalArgumentException("a tree of " + format + ", and this reads "
                    + FORMAT);
        }
        int version = number(tree, "version");
        if (version < OLDEST || version > VERSION) {
            throw new IllegalArgumentException("version " + version + ", and this reads "
                    + READS);
        }
        List<Tune> tunes = new ArrayList<>();
        for (JsonNode one : array(tree, "tunes")) {
            tunes.add(tune(one, version));
        }
        return Check.must(new Multi(tunes));
    }

    /** Reads one source. Its rows are numbers where it has one value a row,
     *  and arrays where it has more (4.1, 4.2). {@code values} is read before
     *  {@code name}, so that the first error is the one that 7.1 step 6
     *  prescribes. */
    private static Source source(JsonNode one, int version) {
        JsonNode written = array(one, "values");
        String name = text(one, "name");
        String reported = Check.named(name);
        List<List<Integer>> rows = new ArrayList<>();
        for (int at = 0; at < written.size(); at++) {
            JsonNode row = written.get(at);
            String named = reported + " at row " + at + " is ";
            if (row.isArray()) {
                if (version < SEVERAL) {
                    throw new IllegalArgumentException("source " + reported + " has a row of"
                            + " several values, and version " + version
                            + " has one value a row");
                }
                if (row.size() < 2 || row.size() > 3) {
                    throw new IllegalArgumentException("a row of " + row.size()
                            + " values in source " + reported + ", and a row is a number"
                            + " or two or three values");
                }
                List<Integer> values = new ArrayList<>();
                for (JsonNode value : row) {
                    values.add(whole(value, named + value));
                }
                rows.add(List.copyOf(values));
            } else {
                rows.add(List.of(whole(row, named + row)));
            }
        }
        for (List<Integer> row : rows) {
            if (row.size() != rows.get(0).size()) {
                throw new IllegalArgumentException("source " + reported + " has rows of "
                        + rows.get(0).size() + " and of " + row.size()
                        + " values, and a source has one shape");
            }
        }
        return new Source(name, new Table<>(List.copyOf(rows), repeat(one)));
    }

    /** One tune in a tree of the current version. */
    public static Tune tune(JsonNode tree) {
        return tune(tree, VERSION);
    }

    /**
     * Reads one transformation, in the order of 7.1 step 7. This checks only
     * that the entries are whole numbers. Their number and size are checked
     * later, with the tune.
     */
    private static Transformation transformation(JsonNode one) {
        JsonNode written = array(one, "entries");
        String name = text(one, "name");
        List<Integer> entries = new ArrayList<>();
        for (int key = 0; key < written.size(); key++) {
            entries.add(whole(written.get(key), Check.named(name) + " at entry " + key
                    + " is " + written.get(key)));
        }
        return new Transformation(name, entries);
    }

    /** Reads one tune in a tree of {@code version}. An older file is
     *  converted to the current structure while it is read: fields that it
     *  cannot have get the value that means the same, and are skipped or an
     *  error where the file has them anyway (2.4, 5.5). The operations up to
     *  version 12 are converted by {@link Version12}. */
    public static Tune tune(JsonNode tree, int version) {
        int count = number(tree, "rows");
        if (count > Tunes.MOST_ROWS) {
            throw new IllegalArgumentException(Check.tooManyRows(count));
        }
        List<Source> sources = new ArrayList<>();
        for (JsonNode one : array(tree, "sources")) {
            sources.add(source(one, version));
        }
        List<Transformation> transformations = new ArrayList<>();
        if (version >= MAPPED) {
            for (JsonNode one : array(tree, "transformations")) {
                transformations.add(transformation(one));
            }
        }
        List<Map<Register, Integer>> registers = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            registers.add(new EnumMap<>(Register.class));
        }
        JsonNode sets = tree.get("registers");
        if (sets != null) {
            if (!sets.isObject()) {
                throw new IllegalArgumentException("registers is " + kind(sets)
                        + ", and this form requires a column a register");
            }
            for (Register register : Register.values()) {
                JsonNode column = sets.get(name(register));
                if (column == null) {
                    continue;
                }
                List<JsonNode> cells = cells(column, count, name(register),
                        version >= CHANGE);
                for (int at = 0; at < count; at++) {
                    int value = whole(cells.get(at), name(register) + " at row " + at
                            + " is " + cells.get(at));
                    if (value != NONE) {
                        registers.get(at).put(register, value);
                    }
                }
            }
        }
        List<Set<Voice>> syncs = new ArrayList<>();
        List<Map<Voice, Integer>> steps = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            syncs.add(EnumSet.noneOf(Voice.class));
            steps.add(new EnumMap<>(Voice.class));
        }
        voices(tree, "syncs", count, version, version >= SYNC, "syncs", false,
                (voice, at, value) -> {
                    if (binary("syncs", voice, at, value, "a sync")) {
                        syncs.get(at).add(voice);
                    }
                });
        // 5.5: from version 13 a -1 leaves the length as it is; in version 12
        // every row has the length of each voice, and 1 is the default. A
        // length outside 1 to 16 is an error of the structure, and is found
        // later
        int left = version >= CHANGE ? NONE : 1;
        voices(tree, "syncSteps", count, version, version >= STEPS, "sync lengths",
                version >= CHANGE, (voice, at, value) -> {
                    if (value != left) {
                        steps.get(at).put(voice, value);
                    }
                });
        // 2.4: a voice with an even sync has a sync length of 2
        voices(tree, "evenSyncs", count, version, version == EVEN, "even syncs", false,
                (voice, at, value) -> {
                    if (binary("evenSyncs", voice, at, value, "an even sync")) {
                        steps.get(at).put(voice, 2);
                    }
                });
        List<Map<Timer, Operation>> operations = new ArrayList<>();
        List<Map<Timer, Shape>> shapes = new ArrayList<>();
        List<Set<Timer>> claims = new ArrayList<>();
        List<Set<Timer>> restores = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            operations.add(new EnumMap<>(Timer.class));
            shapes.add(new EnumMap<>(Timer.class));
            claims.add(EnumSet.noneOf(Timer.class));
            restores.add(EnumSet.noneOf(Timer.class));
        }
        for (Timer timer : Timer.values()) {
            JsonNode columns = tree.get("timer" + timer.name());
            if (columns == null) {
                continue;
            }
            if (!columns.isObject()) {
                throw new IllegalArgumentException("timer" + timer.name() + " is "
                        + kind(columns) + ", and this form requires a column a part of an"
                        + " effect");
            }
            // 2.4: only version 14 has claim and restore, and only later ones
            // claimRestore
            String wrong = claimError(columns::has, timer, version);
            if (wrong != null) {
                throw new IllegalArgumentException(wrong);
            }
            if (version >= CHANGE) {
                Columns read = new Columns(columns, count);
                for (int at = 0; at < count; at++) {
                    Operation effect = operation(read, at, timer, version,
                            claims.get(at), restores.get(at));
                    if (effect != null) {
                        operations.get(at).put(timer, effect);
                    }
                }
                continue;
            }
            for (int at = 0; at < count; at++) {
                Shape shape = effect(columns, at, sources, transformations, timer, count,
                        version);
                if (shape != null) {
                    shapes.get(at).put(timer, shape);
                }
            }
        }
        String title = text(tree, "title");
        String composer = text(tree, "composer");
        String writer = text(tree, "writer");
        String author = tree.has("author") ? text(tree, "author") : "";
        String comments = tree.has("comments") ? text(tree, "comments") : "";
        int rate = number(tree, "rate");
        OptionalInt repeat = repeat(tree);
        if (version < CHANGE) {
            return Tunes.credited(Version12.tune(title, composer, writer, rate, registers,
                    shapes, syncs, steps, repeat, sources, transformations), author, comments);
        }
        List<Row> built = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            built.add(new Row(registers.get(at), operations.get(at), syncs.get(at),
                    steps.get(at), claims.get(at), restores.get(at)));
        }
        return new Tune(title, composer, writer, rate, sources, transformations,
                new Table<>(built, repeat), author, comments);
    }

    /** Reads a whole number that fits an int. Any other value is an error of
     *  the form. */
    private static int whole(JsonNode value, String named) {
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException(named
                    + ", and this form requires a whole number");
        }
        return value.intValue();
    }

    /** Checks that a column has one value for each row. */
    private static void sized(JsonNode column, int rows, String named) {
        sized(column, rows, named, false);
    }

    /** Checks that a column is an array with a cell for each row (1.5). With
     *  {@code runs} a run counts as its number of cells, also in the message
     *  (1.9). */
    private static void sized(JsonNode column, int rows, String named, boolean runs) {
        if (!column.isArray()) {
            throw new IllegalArgumentException(named + " is " + column
                    + ", and this form requires a column");
        }
        long length = column.size();
        if (runs) {
            length = 0;
            for (JsonNode element : column) {
                length += run(element);
            }
        }
        if (length != rows) {
            throw new IllegalArgumentException(named + " is " + length
                    + " values long, and the tune has " + rows + " rows");
        }
    }

    /** A cell where the row leaves the field alone (1.9). */
    private static final JsonNode LEFT = MAKE.numberNode(NONE);

    /** The cells of a column, one for each row. With {@code runs} a number -n
     *  is n cells of {@link #NONE} (1.9). */
    private static List<JsonNode> cells(JsonNode column, int rows, String named,
                                        boolean runs) {
        sized(column, rows, named, runs);
        List<JsonNode> out = new ArrayList<>(rows);
        for (JsonNode element : column) {
            long run = runs ? run(element) : 1;
            if (run == 1) {
                out.add(element);
                continue;
            }
            for (long cell = 0; cell < run; cell++) {
                out.add(LEFT);
            }
        }
        return out;
    }

    /** The number of cells in an element: n for a run -n, and otherwise 1
     *  (1.9). */
    private static long run(JsonNode element) {
        return isWhole(element) && element.intValue() < NONE ? -(long) element.intValue() : 1;
    }

    /** The columns of a timer object or of its mapping, from version 13. A
     *  column is converted and checked when its first cell is read, so that
     *  errors come in the order of 7.1 step 8. */
    private static final class Columns {

        private final JsonNode object;
        private final int rows;
        private final Map<String, List<JsonNode>> read = new HashMap<>();
        private @Nullable Columns mapping;

        Columns(JsonNode object, int rows) {
            this.object = object;
            this.rows = rows;
        }

        /** The value of {@code key}, or null where it is absent. */
        @Nullable JsonNode get(String key) {
            return object.get(key);
        }

        /** The cell of row {@code at} in the column {@code key}.
         *  {@code named} is the column in a message. */
        JsonNode cell(String key, int at, String named) {
            List<JsonNode> cells = read.get(key);
            if (cells == null) {
                cells = cells(object.get(key), rows, named, true);
                read.put(key, cells);
            }
            return cells.get(at);
        }

        /** The columns of the mapping. */
        Columns mapping() {
            Columns out = mapping;
            if (out == null) {
                out = new Columns(object.get("mapping"), rows);
                mapping = out;
            }
            return out;
        }
    }

    /** The target with this number, or an error where {@code version} does
     *  not have it (2.4). The CSV reader uses it too. */
    static Target target(int number, int version) {
        if (version < SEVERAL && number > 13) {
            throw new IllegalArgumentException("target " + number + ", and version "
                    + version + " reaches 0 to 13");
        }
        if (version < SYNC && number > 24) {
            throw new IllegalArgumentException("target " + number + ", and version "
                    + version + " reaches 0 to 24");
        }
        if (version < CHANGE && number > 27) {
            throw new IllegalArgumentException("target " + number + ", and version "
                    + version + " reaches 0 to 27");
        }
        return Tunes.target(number);
    }

    /** Throws where the source of a start does not have the number of values
     *  that its target writes, up to version 12 (8.1). The CSV reader uses it
     *  too. */
    static void fits(Source source, Target target) {
        if (Tunes.columns(source) != Tunes.columns(target)) {
            throw new IllegalArgumentException("a source of " + Tunes.columns(source)
                    + " values a row on " + Tunes.name(target) + ", which reads "
                    + Tunes.columns(target));
        }
    }

    /** Reads the operation of one row on a timer in a file up to version 12,
     *  or null where there is none. The value of {@code shape} decides which
     *  columns are read, and in which order. {@link Version12} makes the
     *  current operation of it (2.4). */
    private static @Nullable Shape effect(JsonNode columns, int at, List<Source> sources,
                                          List<Transformation> transformations,
                                          Timer timer, int rows, int version) {
        int shape = column(columns, "shape", at, timer, rows);
        if (shape == NONE) {
            return null;
        }
        return switch (shape) {
            case START -> {
                int source = column(columns, "source", at, timer, rows);
                // from version 9 a source of 0 is copy from frame (2.4,
                // SPEC.md 3.8)
                boolean copy = source == 0 && version >= FRAME;
                if (!copy && (source < 1 || source > sources.size())) {
                    throw new IllegalArgumentException("row " + at + " starts source "
                            + source + ", and the tune runs " + sources.size());
                }
                Target target = target(column(columns, "target", at, timer, rows), version);
                Prescaler prescaler = Chip.prescaler(column(columns, "prescaler", at, timer,
                        rows));
                int count = column(columns, "count", at, timer, rows);
                boolean timerReset = column(columns, "timerReset", at, timer, rows) == 1;
                boolean placeReset = column(columns, "placeReset", at, timer, rows) == 1;
                boolean deferred = version >= DEFERRED
                        && column(columns, "deferred", at, timer, rows) == 1;
                List<Integer> parts = version >= MAPPED
                        ? mapping(columns, at, timer, rows, transformations)
                        : List.of();
                if (copy) {
                    yield new Begin(Tunes.FRAME, target, prescaler, count, timerReset,
                            placeReset, deferred, parts, cut(columns, at, timer, rows));
                }
                Source started = sources.get(source - 1);
                Cut cut = version >= CUT ? cut(columns, at, timer, rows)
                        : Tunes.whole(started);
                fits(started, target);
                yield new Begin(source, target, prescaler, count, timerReset, placeReset,
                        deferred, parts, cut);
            }
            case RETUNE -> new Other(Tunes.retune(
                    Chip.prescaler(column(columns, "prescaler", at, timer, rows)),
                    column(columns, "count", at, timer, rows),
                    column(columns, "timerReset", at, timer, rows) == 1,
                    column(columns, "placeReset", at, timer, rows) == 1));
            case STOP -> new Other(Tunes.STOP);
            case REMAP -> {
                if (version < MAPPED) {
                    throw shape(at, shape, timer, version);
                }
                yield new Remap(mapping(columns, at, timer, rows, transformations));
            }
            case RECUT -> {
                if (version < CUT) {
                    throw shape(at, shape, timer, version);
                }
                yield new Other(Tunes.recut(cut(columns, at, timer, rows)));
            }
            default -> throw shape(at, shape, timer, version);
        };
    }

    /**
     * Reads the operation of one row on a timer in a file from version 13, or
     * null where there is none (6.2). The cells are read and checked first,
     * in the order of {@link #COLUMNS}, and then the row as a whole:
     *
     * <ul>
     * <li>a stop has no other field of an operation;
     * <li>a target or a deferral needs a source;
     * <li>a cut has a first and a last row.
     * </ul>
     *
     * <p>A claim or a restore goes to {@code claims} and {@code restores}. A
     * source or transformation that the tune does not have is found later,
     * with the tune (SPEC.md 1.11).
     */
    private static @Nullable Operation operation(Columns columns, int at, Timer timer,
                                                 int version, Set<Timer> claims,
                                                 Set<Timer> restores) {
        int source = cell(columns, "source", at, timer);
        int target = cell(columns, "target", at, timer);
        @Nullable Target targets = target == NONE ? null : target(target, VERSION);
        int divides = cell(columns, "prescaler", at, timer);
        Optional<Prescaler> prescaler = divides == NONE ? Optional.empty()
                : Optional.of(Chip.prescaler(divides));
        int count = cell(columns, "count", at, timer);
        int timerReset = flag(columns, "timerReset", at, timer);
        int placeReset = flag(columns, "placeReset", at, timer);
        int deferred = flag(columns, "deferred", at, timer);
        Map<Register, Integer> mapping = parts(columns, at, timer);
        int first = cell(columns, "first", at, timer);
        int last = cell(columns, "last", at, timer);
        int stop = flag(columns, "stop", at, timer);
        if (version < ONE_COLUMN) {
            if (flag(columns, "claim", at, timer) != NONE) {
                claims.add(timer);
            }
            if (flag(columns, "restore", at, timer) != NONE) {
                restores.add(timer);
            }
        } else {
            int cell = cell(columns, "claimRestore", at, timer);
            if (cell != NONE && (cell < 1 || cell > 3)) {
                throw new IllegalArgumentException("timer" + timer.name() + " claimRestore at"
                        + " row " + at + " is " + cell + ", and claimRestore is 1, 2, 3 or "
                        + NONE);
            }
            if (cell != NONE && (cell & 1) != 0) {
                claims.add(timer);
            }
            if (cell != NONE && (cell & 2) != 0) {
                restores.add(timer);
            }
        }
        List<Boolean> sets = List.of(source != NONE, target != NONE, divides != NONE,
                count != NONE, timerReset != NONE, placeReset != NONE, deferred != NONE,
                !mapping.isEmpty(), first != NONE, last != NONE);
        if (stop != NONE) {
            int other = sets.indexOf(true);
            if (other >= 0) {
                throw new IllegalArgumentException("row " + at + " stops Timer " + timer
                        + " and sets " + COLUMNS.get(other) + ", and a stop sets no field");
            }
            return Tunes.STOP;
        }
        if (source == NONE) {
            for (int column : List.of(1, 6)) {
                if (sets.get(column)) {
                    throw new IllegalArgumentException("row " + at + " sets "
                            + COLUMNS.get(column) + " on Timer " + timer + " without a source,"
                            + " and " + COLUMNS.get(column) + " is a field of a start");
                }
            }
        }
        if ((first == NONE) != (last == NONE)) {
            throw new IllegalArgumentException(half(at, timer, first != NONE));
        }
        if (!sets.contains(true)) {
            return null;
        }
        Change change = new Change(prescaler,
                count == NONE ? OptionalInt.empty() : OptionalInt.of(count), mapping,
                first == NONE ? Optional.empty() : Optional.of(new Cut(first, last)),
                timerReset != NONE, placeReset != NONE);
        if (source == NONE) {
            return change;
        }
        return new Start(source, Optional.ofNullable(targets), deferred != NONE, change);
    }

    /** The mapping that row {@code at} sets: the number of a transformation
     *  for each register it lists (6.7). */
    private static Map<Register, Integer> parts(Columns columns, int at, Timer timer) {
        Map<Register, Integer> out = new EnumMap<>(Register.class);
        JsonNode mapping = columns.get("mapping");
        if (mapping == null) {
            return out;
        }
        String named = "Timer " + timer + "'s mapping";
        if (!mapping.isObject()) {
            throw new IllegalArgumentException(named + " is " + kind(mapping)
                    + ", and this form requires a column a register");
        }
        Columns parts = columns.mapping();
        for (Register register : Register.values()) {
            if (parts.get(name(register)) == null) {
                continue;
            }
            String column = named + " " + name(register);
            JsonNode value = parts.cell(name(register), at, column);
            int part = whole(value, column + " at row " + at + " is " + value);
            if (part != NONE) {
                out.put(register, part);
            }
        }
        return out;
    }

    /** The message for a cut with only a first row, or with only a last one
     *  (6.2). The CSV reader uses it too. */
    static String half(int at, Timer timer, boolean first) {
        String set = first ? "first" : "last";
        String other = first ? "last" : "first";
        return "row " + at + " sets " + set + " on Timer " + timer + " without " + other
                + ", and a cut is the two together";
    }

    /** Reads a whole number, or {@link #NONE} where the timer has no such
     *  column. */
    private static int cell(Columns columns, String named, int at, Timer timer) {
        if (columns.get(named) == null) {
            return NONE;
        }
        String column = "Timer " + timer + "'s " + named;
        JsonNode value = columns.cell(named, at, column);
        return whole(value, column + " at row " + at + " is " + value);
    }

    /** Reads a flag, 1 or {@link #NONE} (6.1). */
    private static int flag(Columns columns, String named, int at, Timer timer) {
        int value = cell(columns, named, at, timer);
        if (value != 1 && value != NONE) {
            throw new IllegalArgumentException("timer" + timer + " " + named + " at row " + at
                    + " is " + value + ", and " + named + " is 1 or " + NONE);
        }
        return value;
    }

    /** Reads the first and last row of a cut, up to version 12. Rows outside
     *  the source are found later, with the tune (6.6). */
    private static Cut cut(JsonNode columns, int at, Timer timer, int rows) {
        int first = column(columns, "first", at, timer, rows);
        return new Cut(first, column(columns, "last", at, timer, rows));
    }

    /** The values of {@code shape} that {@code version} has after the stop,
     *  as text for a message. Version 7 added the remap and version 8 the
     *  recut. The CSV reader uses it too. */
    static String shapes(int version) {
        if (version >= CUT) {
            return ", " + STOP + ", " + REMAP + " or " + RECUT;
        }
        if (version >= MAPPED) {
            return ", " + STOP + " or " + REMAP;
        }
        return " or " + STOP;
    }

    /** The error of a {@code shape} that this version does not have. */
    private static IllegalArgumentException shape(int at, int shape, Timer timer,
                                                  int version) {
        return new IllegalArgumentException("row " + at + " sets shape " + shape
                + " on Timer " + timer + ", and a shape is " + NONE + ", " + START + ", "
                + RETUNE + shapes(version));
    }

    /**
     * Reads the mapping of a start or a remap in a file of version 7 to 12
     * (6.7, 6.8). It is 0 for the identity in every part, or an array with a
     * part for each register. An array with only identities is an error, as
     * it must be written as 0.
     */
    private static List<Integer> mapping(JsonNode columns, int at, Timer timer, int rows,
                                         List<Transformation> transformations) {
        if (columns.get("mapping") == null) {
            throw new IllegalArgumentException("Timer " + timer + " has no \"mapping\""
                    + " column");
        }
        JsonNode value = node(columns, "mapping", at, timer, rows);
        if (isWhole(value) && value.intValue() == 0) {
            return List.of();
        }
        boolean wholes = value.isArray();
        boolean identity = true;
        for (JsonNode element : value) {
            wholes = wholes && isWhole(element);
            identity = identity && isWhole(element) && element.intValue() == 0;
        }
        if (!wholes) {
            throw new IllegalArgumentException("Timer " + timer + "'s mapping at row " + at
                    + " is " + value + ", and this form requires 0 or an array of whole"
                    + " numbers");
        }
        if (identity) {
            throw new IllegalArgumentException("Timer " + timer + "'s mapping at row " + at
                    + " is " + value + ", and a mapping of the identity in every part is 0");
        }
        List<Integer> parts = new ArrayList<>();
        for (JsonNode element : value) {
            parts.add(part(element.intValue(), at, transformations));
        }
        return List.copyOf(parts);
    }

    /**
     * Checks the number of a transformation in a file of version 7 to 12, and
     * returns it. The CSV reader uses it too.
     *
     * @throws IllegalArgumentException where the file has no such
     *     transformation
     */
    static int part(int number, int at, List<Transformation> transformations) {
        if (number < 0 || number > transformations.size()) {
            throw new IllegalArgumentException("row " + at + " maps through transformation "
                    + number + ", and the tune has " + transformations.size());
        }
        return number;
    }

    /** Whether a value is a whole number (1.4). */
    private static boolean isWhole(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToInt();
    }

    /** The kind of a value, as text for a message. */
    private static String kind(JsonNode node) {
        if (node.isArray()) {
            return "an array";
        }
        if (node.isObject()) {
            return "an object";
        }
        return String.valueOf(node);
    }

    private static int column(JsonNode columns, String named, int at, Timer timer, int rows) {
        JsonNode column = columns.get(named);
        if (column == null) {
            throw new IllegalArgumentException("Timer " + timer + " has no \"" + named
                    + "\" column");
        }
        return whole(node(columns, named, at, timer, rows), "Timer " + timer + "'s " + named
                + " at row " + at + " is " + column.get(at));
    }

    /** The value of row {@code at} in the column {@code named}. The column
     *  must have one value for each row. */
    private static JsonNode node(JsonNode columns, String named, int at, Timer timer,
                                 int rows) {
        JsonNode column = columns.get(named);
        sized(column, rows, "Timer " + timer + "'s " + named);
        return column.get(at);
    }

    // -------------------------------------------------------------- both

    /** The key of a register: {@code r0} to {@code r13}. */
    public static String name(Register register) {
        return "r" + Chip.number(register);
    }

    /** The target with this name, as in {@code setR0}. */
    public static YMXS.Target target(String said) {
        for (Register register : Register.values()) {
            YMXS.Target target = Tunes.setting(register);
            if (Tunes.name(target).equals(said)) {
                return target;
            }
        }
        throw new IllegalArgumentException("no target is called \"" + said + "\"");
    }

    private static void put(ObjectNode out, String key, OptionalInt repeat) {
        if (repeat.isPresent()) {
            out.put(key, repeat.getAsInt());
        } else {
            out.putNull(key);
        }
    }

    private static OptionalInt repeat(JsonNode tree) {
        JsonNode value = tree.get("repeat");
        if (value == null || value.isNull()) {
            return OptionalInt.empty();
        }
        // a number of more than 32 bits is an error (1.4)
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException("repeat is " + value
                    + ", and this form requires a row number or null");
        }
        return OptionalInt.of(value.intValue());
    }

    private static String text(JsonNode tree, String key) {
        JsonNode value = tree.get(key);
        if (value == null || !value.isTextual()) {
            throw new IllegalArgumentException(key + " is " + value
                    + ", and this form requires a text");
        }
        return value.textValue();
    }

    private static int number(JsonNode tree, String key) {
        JsonNode value = tree.get(key);
        if (value == null || !value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException(key + " is " + value
                    + ", and this form requires a whole number");
        }
        return value.intValue();
    }

    private static JsonNode array(JsonNode tree, String key) {
        JsonNode value = tree.get(key);
        if (value == null || !value.isArray()) {
            throw new IllegalArgumentException(key + " is " + value
                    + ", and this form requires an array");
        }
        return value;
    }
}
