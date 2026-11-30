package org.ymxs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.ToIntFunction;
import org.ymxs.YMXS.Change;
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
 * The structure to a JSON tree and back. {@link Text} writes that tree
 * and reads it, and the escaping, the parsing and the layout are the
 * JSON library's; this class performs the mapping alone.
 *
 * <p>A tune is written column by column. A register's column is one
 * value a row, and a timer's columns one value a row of the operation
 * on that effect, {@link #NONE} where a row leaves it alone. Every
 * column is as long as the tune, so a row is one index across every
 * column.
 *
 * <p>Each timer is a separate object, {@code timerA} to {@code timerD},
 * since one row may act on all four. A timer object appears when some
 * row acts on it, with a column for each field some row sets on it. Its
 * mapping column uses 0 for mappings with only identity parts and arrays
 * of part numbers when a transformation is used, and its first and last
 * columns are the rows of a cut.
 *
 * <p>A source is written by its number, 1 upward into the sources a
 * tune's rows start ({@link Tunes#sources}). The name beside it appears
 * in the tools' reports alone. A part of a mapping is written the same
 * way, 0 for the identity and 1 upward into the transformations the
 * mappings of a tune's rows use ({@link Tunes#transformations}).
 */
public final class Json {

    /** What the tree calls itself. */
    public static final String FORMAT = "ymxs";

    /** The version of the structure this maps, and the version a writer
     *  writes. */
    public static final int VERSION = 13;

    /** The first version with a start, a change and a stop, a timer object
     *  with a column for each field (6.1): a file of a version before it
     *  has a {@code shape} column, and a start, a retune, a stop, a remap or
     *  a recut at a row (2.4). */
    public static final int CHANGE = 13;

    /** The first version with a row's sync lengths: in a file of a version
     *  before it {@code syncSteps} is an error of the form (2.4). */
    public static final int STEPS = 12;

    /** The one version with a row's even syncs, each a sync length of 2:
     *  in a file of another version {@code evenSyncs} is an error of the
     *  form (2.4). */
    public static final int EVEN = 11;

    /** The first version with a row's syncs and the targets of a sync,
     *  {@code syncToneA} to {@code syncToneC}: in a file of a version
     *  before it {@code syncs} and a target of 25 to 27 are errors of the
     *  form (2.4). */
    public static final int SYNC = 10;

    /** The first version with copy from frame, a start of {@code source}
     *  0: in a file of a version before it a source of 0 is an error of the
     *  form (2.4). */
    public static final int FRAME = 9;

    /** The first version with a start's cut and a recut: in a file of a
     *  version before it every start reads with the cut of the whole table
     *  of its source, and a shape of 4 is an error of the form (2.4). */
    public static final int CUT = 8;

    /** The first version with transformations, mappings and a remap: in
     *  a file of a version before it every start reads with the mapping
     *  of no parts, and a shape of 3 is an error of the form (2.4). */
    public static final int MAPPED = 7;

    /** The first version with a start's {@code deferred}: in a file of a
     *  version before it every start reads with it clear (2.4). */
    public static final int DEFERRED = 5;

    /** The first version with sources of several values a row and targets
     *  of several registers: a file of a version before it has one value a
     *  row in every source and a target of 0 to 13 (2.4). */
    public static final int SEVERAL = 4;

    /** The oldest version a reader reads; it reads every version from this
     *  one to {@link #VERSION} (2.4). */
    public static final int OLDEST = 3;

    /** The versions a reader reads, as its report lists them: 3, 4, 5, 6,
     *  7, 8, 9, 10, 11, 12 or 13. */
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

    /** What marks a column where the row left that value alone. It
     *  is free for this, since it fits neither a register nor a part of
     *  an effect. */
    public static final int NONE = -1;

    /** The value of each shape in a file of version 3 to 12. */
    public static final int START = 0;
    public static final int RETUNE = 1;
    public static final int STOP = 2;
    public static final int REMAP = 3;
    public static final int RECUT = 4;

    /** One tune as a JSON tree. */
    public static ObjectNode of(Tune tune) {
        ObjectNode out = MAKE.objectNode();
        out.put("title", tune.title());
        out.put("composer", tune.composer());
        out.put("writer", tune.writer());
        out.put("rate", tune.rate());
        out.put("rows", Tunes.size(tune.table()));
        put(out, "repeat", tune.table().repeat());
        List<Source> sources = Tunes.sources(tune);
        ArrayNode written = out.putArray("sources");
        for (Source source : sources) {
            ObjectNode one = written.addObject();
            one.put("name", Tunes.name(source));
            put(one, "repeat", Tunes.rows(source).repeat());
            // 4.1: a row is a number where the source has one value a row,
            // and an array of its values where it has more
            ArrayNode values = one.putArray("values");
            for (List<Integer> row : Tunes.rows(source).rows()) {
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
        // 3.7: a transformation is its name and its entries, in the
        // number order of SPEC.md 1.9
        List<Transformation> transformations = Tunes.transformations(tune);
        ArrayNode mapped = out.putArray("transformations");
        for (Transformation transformation : transformations) {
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
            column(sets, name(register), rows, register);
        }
        ObjectNode syncs = MAKE.objectNode();
        ObjectNode steps = MAKE.objectNode();
        for (Voice voice : Voice.values()) {
            voices(syncs, voice, rows, row -> row.syncs().contains(voice) ? 1 : 0, 0);
            voices(steps, voice, rows, row -> Tunes.steps(row, voice), 1);
        }
        if (!syncs.isEmpty()) {
            out.set("syncs", syncs);
        }
        if (!steps.isEmpty()) {
            out.set("syncSteps", steps);
        }
        for (Timer timer : Timer.values()) {
            timer(out, timer, rows, sources, transformations);
        }
        return out;
    }

    /** One voice's column of syncs or of sync lengths: the value {@code of}
     *  each row. A voice has a column where some row has a value other than
     *  {@code otherwise}, 0 for a sync and 1 for a sync length (5.4,
     *  5.5). */
    private static void voices(ObjectNode out, Voice voice, List<Row> rows,
            ToIntFunction<Row> of, int otherwise) {
        ArrayNode values = MAKE.arrayNode();
        boolean any = false;
        for (Row row : rows) {
            int value = of.applyAsInt(row);
            values.add(value);
            any = any || value != otherwise;
        }
        if (any) {
            out.set(name(voice), values);
        }
    }

    /** The key of a voice's column of syncs: {@code a}, {@code b} or
     *  {@code c} (5.4). */
    public static String name(Voice voice) {
        return voice.name().toLowerCase(Locale.ROOT);
    }

    /** What a reader does with one value of a voice's column. */
    private interface Cell {
        void read(Voice voice, int at, int value);
    }

    /** The object {@code key} of a voice's column each, syncs, sync lengths
     *  or even syncs (2.4, 5.4, 5.5): each value of each column present, in
     *  voice order and row order, to {@code cell}, which verifies it as it
     *  is read. {@code has} is whether the file's version has the object,
     *  and {@code noun} the plural in the line of another version. */
    private static void voices(JsonNode tree, String key, int count, int version,
            boolean has, String noun, Cell cell) {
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
            sized(column, count, key + " " + name(voice));
            for (int at = 0; at < count; at++) {
                cell.read(voice, at, whole(column.get(at), key + " " + name(voice)
                        + " at row " + at + " is " + column.get(at)));
            }
        }
    }

    /** A value of a column of syncs or of even syncs, 0 or 1 (5.4): whether
     *  it is 1. {@code one} is the singular of the error of another
     *  value. */
    private static boolean binary(String key, Voice voice, int at, int value, String one) {
        if (value != 0 && value != 1) {
            throw new IllegalArgumentException(key + " " + name(voice) + " at row " + at
                    + " is " + value + ", and " + one + " is 0 or 1");
        }
        return value == 1;
    }

    /**
     * Encodes a mapping as 0 when every part is identity, including an
     * empty mapping. Otherwise, writes an array in part order: 0 for
     * identity and the transformation number for a lookup (json.md
     * 6.7).
     */
    private static JsonNode mapping(Mapping mapping, List<Transformation> transformations) {
        if (Tunes.isIdentity(mapping)) {
            return MAKE.numberNode(0);
        }
        ArrayNode out = MAKE.arrayNode();
        for (Part part : mapping.parts()) {
            out.add(Tunes.number(transformations, part));
        }
        return out;
    }

    /** One register's column: its value on every row, and {@link #NONE}
     *  where the row does not set it. Only a register some row sets has a
     *  column. */
    private static void column(ObjectNode out, String named, List<Row> rows,
                               Register register) {
        ArrayNode values = MAKE.arrayNode();
        boolean any = false;
        for (Row row : rows) {
            Integer value = row.registers().get(register);
            values.add(value == null ? NONE : value.intValue());
            any = any || value != null;
        }
        if (any) {
            out.set(named, values);
        }
    }

    /** The columns of a timer object of this version, in the order an
     *  emitter writes them and a reader reads them (6.1). */
    static final List<String> COLUMNS = List.of("source", "target", "prescaler", "count",
            "timerReset", "placeReset", "deferred", "mapping", "first", "last", "stop");

    /** One timer's columns: the operation on that effect at every row, and
     *  {@link #NONE} where the row leaves a field. Only a timer some row
     *  acts on has an object, with a column for each field some row sets
     *  (6.1). */
    private static void timer(ObjectNode out, Timer timer, List<Row> rows,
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
        List<ArrayNode> columns = new ArrayList<>();
        boolean[] set = new boolean[COLUMNS.size()];
        for (int column = 0; column < COLUMNS.size(); column++) {
            columns.add(MAKE.arrayNode());
        }
        for (Row row : rows) {
            Operation effect = row.operations().get(timer);
            List<JsonNode> cells = effect == null ? cells() : cells(effect, sources,
                    transformations);
            for (int column = 0; column < COLUMNS.size(); column++) {
                JsonNode cell = cells.get(column);
                columns.get(column).add(cell);
                set[column] = set[column] || !(cell.isInt() && cell.intValue() == NONE);
            }
        }
        ObjectNode into = out.putObject("timer" + timer.name());
        for (int column = 0; column < COLUMNS.size(); column++) {
            if (set[column]) {
                into.set(COLUMNS.get(column), columns.get(column));
            }
        }
    }

    /** The cells of a row that leaves the timer alone, {@link #NONE} in
     *  every column. */
    private static List<JsonNode> cells() {
        List<JsonNode> out = new ArrayList<>();
        for (int column = 0; column < COLUMNS.size(); column++) {
            out.add(MAKE.numberNode(NONE));
        }
        return out;
    }

    /** The cells of one operation, in the order of {@link #COLUMNS}: a start
     *  sets its source, its target and its deferral, and the fields of its
     *  change; a change sets the fields it has and its two resets; a stop
     *  sets {@code stop} (6.2). */
    private static List<JsonNode> cells(Operation effect, List<Source> sources,
                                        List<Transformation> transformations) {
        List<JsonNode> out = cells();
        Change change;
        switch (effect) {
            case Start start -> {
                out.set(0, MAKE.numberNode(Tunes.number(sources, start.connection())));
                out.set(1, MAKE.numberNode(Tunes.number(Tunes.target(start.connection()))));
                out.set(6, flag(start.deferred()));
                change = start.change();
            }
            case Change one -> change = one;
            case Stop ignored -> {
                out.set(10, flag(true));
                return out;
            }
        }
        change.prescaler().ifPresent(prescaler ->
                out.set(2, MAKE.numberNode(Chip.divides(prescaler))));
        change.count().ifPresent(count -> out.set(3, MAKE.numberNode(count)));
        out.set(4, flag(change.timerReset()));
        out.set(5, flag(change.placeReset()));
        change.mapping().ifPresent(mapping -> out.set(7, mapping(mapping, transformations)));
        change.cut().ifPresent(cut -> {
            out.set(8, MAKE.numberNode(cut.first()));
            out.set(9, MAKE.numberNode(cut.last()));
        });
        return out;
    }

    /** The cell of a field that is set or clear: 1 or {@link #NONE}. */
    private static JsonNode flag(boolean set) {
        return MAKE.numberNode(set ? 1 : NONE);
    }

    // ----------------------------------------------------------------- in

    /** The multi in {@code tree}.
     *
     * @throws IllegalArgumentException where the tree is not this form, or
     *     is a structure no player plays
     */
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

    /** One source out of its object: the rows of {@code values}, a number
     *  each where the source has one value a row and an array each where
     *  it has two or three, one shape through the source (4.1, 4.2).
     *  {@code values} is read before {@code name}, as 7.1 step 6 orders
     *  them, and the size of a row before its values. A line of an error
     *  has the name through {@link Check#named} (8.1). */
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
                rows.add(values);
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
        OptionalInt repeat = repeat(one);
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

    /** One tune out of a JSON tree, read as the version this form
     *  writes. */
    public static Tune tune(JsonNode tree) {
        return tune(tree, VERSION);
    }

    /**
     * Reads entries, name, then each entry in key order (json.md 7.1
     * step 7). Parsing checks whole numbers; the structure check later
     * validates entry count and byte range. Error reports escape the
     * name through {@link Check#named}.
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

    /** One tune out of a JSON tree of {@code version}: a file of version 3
     *  has one value a row and a target of 0 to 13, and another shape in it
     *  is an error of the form; a file of version 4 or 3 has every start
     *  with {@code deferred} clear; a file of version 6 or before has every
     *  start with the mapping of no parts, and its {@code transformations}
     *  and {@code mapping} are skipped; a file of version 7 or before has
     *  every start under the whole table of its source, and its
     *  {@code first} and {@code last} are skipped; a file of version 11
     *  has each voice of a row's even syncs at a sync length of 2; a file of
     *  version 12 or before has a timer object of a {@code shape} column
     *  (2.4). */
    public static Tune tune(JsonNode tree, int version) {
        int count = number(tree, "rows");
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
        List<Map<Timer, Operation>> operations = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            registers.add(new EnumMap<>(Register.class));
            operations.add(new EnumMap<>(Timer.class));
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
                sized(column, count, name(register));
                for (int at = 0; at < count; at++) {
                    int value = whole(column.get(at), name(register) + " at row " + at
                            + " is " + column.get(at));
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
        voices(tree, "syncs", count, version, version >= SYNC, "syncs",
                (voice, at, value) -> {
                    if (binary("syncs", voice, at, value, "a sync")) {
                        syncs.get(at).add(voice);
                    }
                });
        // 5.5: 1 is the voice left out, and every other whole number its
        // sync length, so one outside 1 to 16 is an error of the structure
        voices(tree, "syncSteps", count, version, version >= STEPS, "sync lengths",
                (voice, at, value) -> {
                    if (value != 1) {
                        steps.get(at).put(voice, value);
                    }
                });
        // 2.4: a voice among the even syncs of a row of version 11 has a
        // sync length of 2
        voices(tree, "evenSyncs", count, version, version == EVEN, "even syncs",
                (voice, at, value) -> {
                    if (binary("evenSyncs", voice, at, value, "an even sync")) {
                        steps.get(at).put(voice, 2);
                    }
                });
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
            for (int at = 0; at < count; at++) {
                Operation effect = version >= CHANGE
                        ? operation(columns, at, sources, transformations, timer, count)
                        : effect(columns, at, sources, transformations, timer, count, version);
                if (effect != null) {
                    operations.get(at).put(timer, effect);
                }
            }
        }
        List<Row> built = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            built.add(new Row(registers.get(at), operations.get(at), syncs.get(at),
                    steps.get(at)));
        }
        Tune tune = new Tune(text(tree, "title"), text(tree, "composer"),
                text(tree, "writer"), number(tree, "rate"),
                new Table<>(built, repeat(tree)));
        List<String> wrong = Check.declared(sources, transformations, tune);
        if (!wrong.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", wrong));
        }
        return tune;
    }

    /** A value of a column, which fits an int: a number past it is no
     *  value of this form, as one that is not whole is no value of it. */
    private static int whole(JsonNode value, String named) {
        if (!value.isIntegralNumber() || !value.canConvertToInt()) {
            throw new IllegalArgumentException(named
                    + ", and this form requires a whole number");
        }
        return value.intValue();
    }

    /** A column is one value a row, so its length is the tune's. */
    private static void sized(JsonNode column, int rows, String named) {
        if (!column.isArray()) {
            throw new IllegalArgumentException(named + " is " + column
                    + ", and this form requires a column");
        }
        if (column.size() != rows) {
            throw new IllegalArgumentException(named + " is " + column.size()
                    + " values long, and the tune has " + rows + " rows");
        }
    }

    /** The target of a number, read against the version: a file of
     *  version 3 reaches 0 to 13 (2.4). The CSV reader calls it too. */
    static Target target(int number, int version) {
        if (version < SEVERAL && number > 13) {
            throw new IllegalArgumentException("target " + number + ", and version "
                    + version + " reaches 0 to 13");
        }
        if (version < SYNC && number > 24) {
            throw new IllegalArgumentException("target " + number + ", and version "
                    + version + " reaches 0 to 24");
        }
        return Tunes.target(number);
    }

    /** One row's operation on the effect of one timer in a file of version
     *  3 to 12, or null where the row leaves it alone. The columns are read
     *  in the order the shape selects them, each verified as it is read,
     *  and a start's source is verified to have the values a row its target
     *  reads as the start is built (8.1). A start sets every field, a
     *  retune is a change of the prescaler and the count with its resets,
     *  and a remap and a recut are a change of the mapping and of the cut,
     *  both resets clear (2.4). */
    private static @Nullable Operation effect(JsonNode columns, int at, List<Source> sources,
                                           List<Transformation> transformations,
                                           Timer timer, int rows, int version) {
        int shape = column(columns, "shape", at, timer, rows);
        if (shape == NONE) {
            return null;
        }
        return switch (shape) {
            case START -> {
                int source = column(columns, "source", at, timer, rows);
                // source 0 is copy from frame, from version 9 (2.4, SPEC.md 3.8)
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
                Mapping mapping = version >= MAPPED
                        ? mapping(columns, at, timer, rows, transformations)
                        : Tunes.NO_PARTS;
                if (copy) {
                    yield Tunes.copying(target, prescaler, count, timerReset, placeReset,
                            deferred, mapping, cut(columns, at, timer, rows));
                }
                yield Tunes.starting(target, sources.get(source - 1), prescaler, count,
                        timerReset, placeReset, deferred, mapping,
                        version >= CUT
                                ? cut(columns, at, timer, rows)
                                : Tunes.whole(sources.get(source - 1)));
            }
            case RETUNE -> Tunes.retune(
                    Chip.prescaler(column(columns, "prescaler", at, timer, rows)),
                    column(columns, "count", at, timer, rows),
                    column(columns, "timerReset", at, timer, rows) == 1,
                    column(columns, "placeReset", at, timer, rows) == 1);
            case STOP -> Tunes.STOP;
            case REMAP -> {
                if (version < MAPPED) {
                    throw shape(at, shape, timer, version);
                }
                yield Tunes.remap(mapping(columns, at, timer, rows, transformations));
            }
            case RECUT -> {
                if (version < CUT) {
                    throw shape(at, shape, timer, version);
                }
                yield Tunes.recut(cut(columns, at, timer, rows));
            }
            default -> throw shape(at, shape, timer, version);
        };
    }

    /**
     * One row's operation on the effect of one timer in a file of this
     * version, or null where the row leaves it alone (6.2). The columns are
     * read in the order of {@link #COLUMNS}, each verified as it is read,
     * an absent column a column of {@link #NONE}; then the row: a stop sets
     * no other column, a start alone sets a target or a deferral, and a cut
     * is its first row and its last row together. A start's source is
     * verified to have the values a row its target reads as the start is
     * built (8.1).
     */
    private static @Nullable Operation operation(JsonNode columns, int at,
            List<Source> sources, List<Transformation> transformations, Timer timer,
            int rows) {
        int source = cell(columns, "source", at, timer, rows);
        if (source != NONE && (source < 0 || source > sources.size())) {
            throw new IllegalArgumentException("row " + at + " starts source " + source
                    + ", and the tune runs " + sources.size());
        }
        int target = cell(columns, "target", at, timer, rows);
        @Nullable Target targets = target == NONE ? null : target(target, VERSION);
        int divides = cell(columns, "prescaler", at, timer, rows);
        Optional<Prescaler> prescaler = divides == NONE ? Optional.empty()
                : Optional.of(Chip.prescaler(divides));
        int count = cell(columns, "count", at, timer, rows);
        int timerReset = flag(columns, "timerReset", at, timer, rows);
        int placeReset = flag(columns, "placeReset", at, timer, rows);
        int deferred = flag(columns, "deferred", at, timer, rows);
        Optional<Mapping> mapping = Optional.empty();
        boolean mapped = false;
        if (columns.get("mapping") != null) {
            JsonNode value = node(columns, "mapping", at, timer, rows);
            mapped = !(isWhole(value) && value.intValue() == NONE);
            if (mapped) {
                mapping = Optional.of(mapping(value, at, timer, transformations));
            }
        }
        int first = cell(columns, "first", at, timer, rows);
        int last = cell(columns, "last", at, timer, rows);
        int stop = flag(columns, "stop", at, timer, rows);
        List<Boolean> sets = List.of(source != NONE, target != NONE, divides != NONE,
                count != NONE, timerReset != NONE, placeReset != NONE, deferred != NONE,
                mapped, first != NONE, last != NONE);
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
        Target on = targets != null ? targets : target(target, VERSION);
        if (source == 0) {
            return new Start(new YMXS.CopyFromFrame(on), deferred != NONE, change);
        }
        return Tunes.starting(on, sources.get(source - 1), deferred != NONE, change);
    }

    /** The line of a cut of a first row alone or of a last row alone at row
     *  {@code at}, {@code first} where it is the first (6.2). The CSV reader
     *  calls it too. */
    static String half(int at, Timer timer, boolean first) {
        String set = first ? "first" : "last";
        String other = first ? "last" : "first";
        return "row " + at + " sets " + set + " on Timer " + timer + " without " + other
                + ", and a cut is the two together";
    }

    /** A cell of a column of a whole number of a timer object of this
     *  version: {@link #NONE} where the column is absent. */
    private static int cell(JsonNode columns, String named, int at, Timer timer, int rows) {
        if (columns.get(named) == null) {
            return NONE;
        }
        return column(columns, named, at, timer, rows);
    }

    /** A cell of a column of a field that is set or clear, 1 or {@link
     *  #NONE} (6.1). */
    private static int flag(JsonNode columns, String named, int at, Timer timer, int rows) {
        int value = cell(columns, named, at, timer, rows);
        if (value != 1 && value != NONE) {
            throw new IllegalArgumentException("timer" + timer + " " + named + " at row " + at
                    + " is " + value + ", and " + named + " is 1 or " + NONE);
        }
        return value;
    }

    /** The cut of a start or a recut: {@code first}, then {@code last}, each
     *  a whole number. Its range against the source is an error of the
     *  structure (6.6). */
    private static Cut cut(JsonNode columns, int at, Timer timer, int rows) {
        int first = column(columns, "first", at, timer, rows);
        return new Cut(first, column(columns, "last", at, timer, rows));
    }

    /** The shapes of a version after the stop, as the line of a shape
     *  outside them lists them: none before {@link #MAPPED}, the remap
     *  before {@link #CUT}, and the remap and the recut from it. The CSV
     *  reader calls it too. */
    static String shapes(int version) {
        if (version >= CUT) {
            return ", " + STOP + ", " + REMAP + " or " + RECUT;
        }
        if (version >= MAPPED) {
            return ", " + STOP + " or " + REMAP;
        }
        return " or " + STOP;
    }

    /** The error of a shape outside the shapes of {@code version}. */
    private static IllegalArgumentException shape(int at, int shape, Timer timer,
                                                  int version) {
        return new IllegalArgumentException("row " + at + " sets shape " + shape
                + " on Timer " + timer + ", and a shape is " + NONE + ", " + START + ", "
                + RETUNE + shapes(version));
    }

    /**
     * Reads the mapping for a start or remap. Verify the column exists
     * and has the tune's row count, then accept scalar 0 or an array of
     * whole numbers. Reject arrays of only identity parts, including an
     * empty array, before resolving each number against the
     * transformation list (json.md 6.7).
     */
    private static Mapping mapping(JsonNode columns, int at, Timer timer, int rows,
                                   List<Transformation> transformations) {
        if (columns.get("mapping") == null) {
            throw new IllegalArgumentException("Timer " + timer + " has no \"mapping\""
                    + " column");
        }
        return mapping(node(columns, "mapping", at, timer, rows), at, timer, transformations);
    }

    /** The mapping of a cell of the mapping column: 0, or an array of whole
     *  numbers other than the identity in every part, each resolved
     *  against the transformations (6.7). */
    private static Mapping mapping(JsonNode value, int at, Timer timer,
                                   List<Transformation> transformations) {
        if (isWhole(value) && value.intValue() == 0) {
            return Tunes.NO_PARTS;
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
        List<Part> parts = new ArrayList<>();
        for (JsonNode element : value) {
            parts.add(part(element.intValue(), at, transformations));
        }
        return new Mapping(parts);
    }

    /**
     * Resolves a file part number: 0 is identity, otherwise the number
     * selects a transformation from 1 upward in file order. The CSV
     * reader uses the same resolution.
     *
     * @throws IllegalArgumentException if the number is outside the
     * transformation list
     */
    static Part part(int number, int at, List<Transformation> transformations) {
        if (number < 0 || number > transformations.size()) {
            throw new IllegalArgumentException("row " + at + " maps through transformation "
                    + number + ", and the tune has " + transformations.size());
        }
        return number == 0 ? Tunes.IDENTITY : transformations.get(number - 1);
    }

    /** Whether a node is a whole number of this form (1.4). */
    private static boolean isWhole(JsonNode value) {
        return value.isIntegralNumber() && value.canConvertToInt();
    }

    /** The kind of a node, for a fault message. */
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

    /** The value at row {@code at} of the column {@code named}, which is
     *  present, verified to be a column as long as the tune. */
    private static JsonNode node(JsonNode columns, String named, int at, Timer timer,
                                 int rows) {
        JsonNode column = columns.get(named);
        sized(column, rows, "Timer " + timer + "'s " + named);
        return column.get(at);
    }

    // -------------------------------------------------------------- both

    /** The name of a register in a form: {@code r0} to {@code r13}. */
    public static String name(Register register) {
        return "r" + Chip.number(register);
    }

    /** The target of a written name, {@code setR0} upward. */
    public static YMXS.Target target(String said) {
        for (Register register : Register.values()) {
            YMXS.Target target = Tunes.setting(register);
            if (Tunes.name(target).equals(said)) {
                return target;
            }
        }
        throw new IllegalArgumentException("no target is called \"" + said + "\"");
    }

    private static void put(List<Map<Register, Integer>> rows, int count, int at,
                            Register register, int value) {
        if (at < 0 || at >= count) {
            throw new IllegalArgumentException(name(register) + " sets row " + at + ", and the"
                    + " tune runs " + count + " rows");
        }
        rows.get(at).put(register, value);
    }

    private static void put(List<Map<Timer, Operation>> rows, int count, int at, Timer timer,
                            Operation effect) {
        if (at < 0 || at >= count) {
            throw new IllegalArgumentException("Timer " + timer + " acts on row "
                    + at + ", and the tune runs " + count + " rows");
        }
        rows.get(at).put(timer, effect);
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
        // a whole number fits 32 bits (1.4), and a larger one is no row number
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

    private static boolean flag(JsonNode tree, String key) {
        JsonNode value = tree.get(key);
        if (value == null || !value.isBoolean()) {
            throw new IllegalArgumentException(key + " is " + value
                    + ", and this form requires true or false");
        }
        return value.booleanValue();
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
