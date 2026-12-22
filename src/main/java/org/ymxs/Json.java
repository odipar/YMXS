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
 * The structure to a JSON tree and back. {@link Text} writes that tree
 * and reads it, and the escaping, the parsing and the layout are the
 * JSON library's; this class performs the mapping alone.
 *
 * <p>A tune is written column by column. A register's column is one
 * cell a row, and a timer's columns one cell a row of the operation on
 * that effect, {@link #NONE} where a row leaves it alone. Every column is
 * R cells, a run of n cells of {@link #NONE} the one element -n (1.9), so
 * a row is one cell across every column.
 *
 * <p>Each timer is a separate object, {@code timerA} to {@code timerD},
 * since one row may act on all four. A timer object appears when some
 * row acts on it, with a column for each field some row sets on it. Its
 * mapping is an object of a column a register some row sets a part of,
 * as {@code registers} is, and its first and last columns are the rows of
 * a cut.
 *
 * <p>The source of a start is its number, 1 upward into the sources of
 * the tune and 0 for copy from frame. The name beside a source appears in
 * the tools' reports alone. A part of a mapping is a number the same way,
 * 0 for the identity and 1 upward into the transformations of the tune.
 */
public final class Json {

    /** What the tree calls itself. */
    public static final String FORMAT = "ymxs";

    /** The version of the structure this maps, and the version a writer
     *  writes. */
    public static final int VERSION = 15;

    /** The first version with a row's claims and restores in one column of
     *  a timer object, {@code claimRestore} (6.1): in a file of a version
     *  before it that column is an error of the form, as {@code claim} and
     *  {@code restore} are in a file of this version (2.4). */
    public static final int ONE_COLUMN = 15;

    /** The first version with a row's claims and restores, and the one
     *  version with the columns {@code claim} and {@code restore} of a timer
     *  object (6.1): in a file of a version before it either column is an
     *  error of the form (2.4). */
    public static final int CLAIMS = 14;

    /** The first version with a start, a change and a stop, a timer object
     *  with a column for each field (6.1), sources and transformations a
     *  start and a mapping select by number, sync lengths a voice keeps
     *  (5.5) and the targets {@code syncVoiceA} to {@code syncVoiceC}: a
     *  file of a version before it has a {@code shape} column, and a start,
     *  a retune, a stop, a remap or a recut at a row, a sync length of each
     *  voice at each row, and a target of 28 to 30 is an error of the form
     *  there (2.4). */
    public static final int CHANGE = 13;

    /** The first version with a row's sync lengths: in a file of a version
     *  before it {@code syncSteps} is an error of the form (2.4). */
    public static final int STEPS = 12;

    /** The one version with a row's even syncs, each a sync length of 2:
     *  in a file of another version {@code evenSyncs} is an error of the
     *  form (2.4). */
    public static final int EVEN = 11;

    /** The first version with a row's syncs and the targets {@code
     *  syncToneA} to {@code syncToneC}: in a file of a version before it
     *  {@code syncs} and a target of 25 to 27 are errors of the form
     *  (2.4). */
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
     *  a file of a version before it every start reads with the identity
     *  for every register of its target, and a shape of 3 is an error of
     *  the form (2.4). */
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
     *  7, 8, 9, 10, 11, 12, 13, 14 or 15. */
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
            // 4.1: a row is a number where the source has one value a row,
            // and an array of its values where it has more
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
        // 3.7: a transformation is its name and its entries, in the
        // number order of the tune's list (SPEC.md 1.9)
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

    /** One voice's column of syncs: 1 at a row that syncs the voice and 0
     *  at another. A voice has a column where some row syncs it (5.4). */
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
     *  or even syncs (2.4, 5.4, 5.5): each cell of each column present, in
     *  voice order and row order, to {@code cell}, which verifies it as it
     *  is read. {@code has} is whether the file's version has the object,
     *  {@code noun} the plural in the line of another version, and {@code
     *  runs} whether its columns have runs (1.9). */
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

    /** What a column reads of one row: its value, or null where the row
     *  leaves it. */
    private interface Valued {
        @Nullable Integer of(Row row);
    }

    /** One column of a register, of a part of a mapping or of a voice's
     *  sync length: its value on every row, and {@link #NONE} where the row
     *  leaves it, each run of {@link #NONE} one element (1.9). A column is
     *  written where some row has a value for it (5.2, 5.5, 6.7). */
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

    /** The elements of a column of {@code cells}: each run of n cells of
     *  {@link #NONE}, between two other cells or between a cell and an end
     *  of the column, the one element -n, and every other cell one element,
     *  so a column has one encoding (1.9). */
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

    /** The columns of a timer object of this version, in the order an
     *  emitter writes them and a reader reads them (6.1). */
    static final List<String> COLUMNS = List.of("source", "target", "prescaler", "count",
            "timerReset", "placeReset", "deferred", "mapping", "first", "last", "stop",
            "claimRestore");

    /** The place of the claim and the restore among {@link #COLUMNS}. */
    static final int CLAIM_RESTORE = COLUMNS.indexOf("claimRestore");

    /** The place of the mapping among {@link #COLUMNS}. */
    private static final int MAPPING = COLUMNS.indexOf("mapping");

    /** One timer's columns: the operation on that effect at every row, and
     *  {@link #NONE} where the row leaves a field, each run of {@link #NONE}
     *  one element (1.9). Only a timer some row acts on, claims or restores
     *  has an object, with a column for each field some row sets (6.1).
     *  Its mapping is an object of a column a register some row sets a part
     *  of (6.7). */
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

    /** The cells of a row that leaves the timer alone, {@link #NONE} in
     *  every column. */
    private static List<Integer> cells() {
        List<Integer> out = new ArrayList<>();
        for (int column = 0; column < COLUMNS.size(); column++) {
            out.add(NONE);
        }
        return out;
    }

    /** The cells of one operation, in the order of {@link #COLUMNS}, the
     *  mapping left to its object: a start sets its source, its target
     *  where it has one and its deferral, and the fields of its change; a
     *  change sets the fields it has and its two resets; a stop sets {@code
     *  stop} (6.2). */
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

    /** The cell of a field that is set or clear: 1 or {@link #NONE}. */
    private static int flag(boolean set) {
        return set ? 1 : NONE;
    }

    /** The cell of the claim and the restore of {@code timer} at {@code
     *  row}: 1 for a claim plus 2 for a restore, and {@link #NONE} for
     *  neither (6.1). The CSV writer calls it too. */
    static int claimRestore(Row row, Timer timer) {
        int cell = (row.claims().contains(timer) ? 1 : 0)
                + (row.restores().contains(timer) ? 2 : 0);
        return cell == 0 ? NONE : cell;
    }

    /** The error of a claim or a restore column that a file of {@code
     *  version} does not have, or null (2.4): {@code claim}, then {@code
     *  restore}, in a file of a version other than {@link #CLAIMS}, then
     *  {@code claimRestore} in a file of a version before {@link
     *  #ONE_COLUMN}. {@code has} is whether the timer has a column of a
     *  name. The CSV reader calls it too. */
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
     *  start with the identity for every register of its target, and its
     *  {@code transformations} and {@code mapping} are skipped; a file of
     *  version 7 or before has every start under the whole table of its
     *  source, and its {@code first} and {@code last} are skipped; a file of
     *  version 11 has each voice of a row's even syncs at a sync length of
     *  2; a file of version 12 or before has a timer object of a {@code
     *  shape} column and a sync length of each voice at each row, and the
     *  lists and the sync lengths of its tune are built as {@link
     *  Version12} builds them (2.4, 5.5); in a file of version 13 to 15 a
     *  column of {@code registers}, of {@code syncSteps}, of a timer object
     *  and of its mapping is read with its runs (1.9). */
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
        // 5.5: -1 is the length the row leaves, and every other whole number
        // the length it sets, so one outside 1 to 16 is an error of the
        // structure; in a file of version 12, 1 is the voice left out and
        // every other whole number its sync length at the row
        int left = version >= CHANGE ? NONE : 1;
        voices(tree, "syncSteps", count, version, version >= STEPS, "sync lengths",
                version >= CHANGE, (voice, at, value) -> {
                    if (value != left) {
                        steps.get(at).put(voice, value);
                    }
                });
        // 2.4: a voice among the even syncs of a row of version 11 has a
        // sync length of 2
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
            // 2.4: a claim or a restore column of another version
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
        sized(column, rows, named, false);
    }

    /** A column is R cells, R the rows of the tune (1.5): the line of a
     *  value other than an array, and of another number of cells, L the
     *  cells once the runs are read where {@code runs} is set (1.9). */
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

    /** A cell of a run, {@link #NONE} (1.9). */
    private static final JsonNode LEFT = MAKE.numberNode(NONE);

    /** The R cells of a column, verified to be a column of R cells: with
     *  {@code runs}, an element -n below -1 is n cells of {@link #NONE} and
     *  every other element one cell (1.9); without, each element is one
     *  cell. */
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

    /** The number of cells of an element of a column of runs (1.9): n for a
     *  whole number -n below -1, and 1 for every other element. */
    private static long run(JsonNode element) {
        return isWhole(element) && element.intValue() < NONE ? -(long) element.intValue() : 1;
    }

    /** The columns of an object of a file of this version, a timer object or
     *  its mapping: a column is read into its R cells, the runs expanded
     *  (1.9), and verified at the first read of a cell of it, in the order
     *  of 7.1 step 8. */
    private static final class Columns {

        private final JsonNode object;
        private final int rows;
        private final Map<String, List<JsonNode>> read = new HashMap<>();
        private @Nullable Columns mapping;

        Columns(JsonNode object, int rows) {
            this.object = object;
            this.rows = rows;
        }

        /** The member {@code key}, or null where it is absent. */
        @Nullable JsonNode get(String key) {
            return object.get(key);
        }

        /** Cell {@code at} of the column {@code key}, which is present: {@code
         *  named} is the column in its lines. */
        JsonNode cell(String key, int at, String named) {
            List<JsonNode> cells = read.get(key);
            if (cells == null) {
                cells = cells(object.get(key), rows, named, true);
                read.put(key, cells);
            }
            return cells.get(at);
        }

        /** The columns of the mapping, which is present and an object. */
        Columns mapping() {
            Columns out = mapping;
            if (out == null) {
                out = new Columns(object.get("mapping"), rows);
                mapping = out;
            }
            return out;
        }
    }

    /** The target of a number, read against the version: a file of
     *  version 3 reaches 0 to 13, of version 4 to 9 0 to 24, and of version
     *  10 to 12 0 to 27 (2.4). The CSV reader calls it too. */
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

    /** The line of a start of a file of version 3 to 12 whose source has
     *  other values a row than its target reads (8.1). The CSV reader calls
     *  it too. */
    static void fits(Source source, Target target) {
        if (Tunes.columns(source) != Tunes.columns(target)) {
            throw new IllegalArgumentException("a source of " + Tunes.columns(source)
                    + " values a row on " + Tunes.name(target) + ", which reads "
                    + Tunes.columns(target));
        }
    }

    /** One row's operation on the effect of one timer in a file of version
     *  3 to 12, or null where the row leaves it alone. The columns are read
     *  in the order the shape selects them, each verified as it is read,
     *  and a start's source is verified to have the values a row its target
     *  reads as the start is built (8.1). A start sets every field, a
     *  retune is a change of the prescaler and the count with its resets,
     *  and a remap and a recut are a change of the mapping and of the cut,
     *  both resets clear (2.4). */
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
     * One row's operation on the effect of one timer in a file of version
     * 13 to 15, or null where the row leaves it alone (6.2). The cells of
     * the row are read in the order of {@link #COLUMNS}, each verified as it
     * is read, an absent column a column of {@link #NONE}, the mapping a
     * column a register in register order, the claim and the restore into
     * {@code claims} and {@code restores}, from {@code claim} and {@code
     * restore} in a file of version 14; then the row: a stop sets no
     * column of an operation, a start alone sets a target or a deferral,
     * and a cut is its first row and its last row together. A source and a
     * part are read into the structure as they are, and one outside the
     * lists of the tune is an error of the structure (SPEC.md 1.11).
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

    /** The parts the mapping of a timer object of this version sets at row
     *  {@code at}: the object of a column a register, each present column
     *  read in register order, a value other than {@link #NONE} the number
     *  of the part of that register (6.7). */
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
    private static int cell(Columns columns, String named, int at, Timer timer) {
        if (columns.get(named) == null) {
            return NONE;
        }
        String column = "Timer " + timer + "'s " + named;
        JsonNode value = columns.cell(named, at, column);
        return whole(value, column + " at row " + at + " is " + value);
    }

    /** A cell of a column of a field that is set or clear, 1 or {@link
     *  #NONE} (6.1). */
    private static int flag(Columns columns, String named, int at, Timer timer) {
        int value = cell(columns, named, at, timer);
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
     * Reads the mapping of a start or a remap of a file of version 7 to 12
     * (6.8). Verify the column exists and has the tune's row count, then
     * accept scalar 0 or an array of whole numbers. Reject arrays of only
     * identity parts, including an empty array, before verifying each
     * number against the transformations of the file (json.md 6.7). The
     * mapping 0 is the list of no parts.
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
     * Verifies a part number of a file of version 7 to 12: 0 is identity,
     * otherwise the number selects a transformation from 1 upward in file
     * order. The CSV reader uses the same verification.
     *
     * @throws IllegalArgumentException if the number is outside the
     * transformation list
     */
    static int part(int number, int at, List<Transformation> transformations) {
        if (number < 0 || number > transformations.size()) {
            throw new IllegalArgumentException("row " + at + " maps through transformation "
                    + number + ", and the tune has " + transformations.size());
        }
        return number;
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

    private static JsonNode array(JsonNode tree, String key) {
        JsonNode value = tree.get(key);
        if (value == null || !value.isArray()) {
            throw new IllegalArgumentException(key + " is " + value
                    + ", and this form requires an array");
        }
        return value;
    }
}
