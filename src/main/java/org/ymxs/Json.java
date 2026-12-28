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
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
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
 * {@code mapping} is an object with a column for each register, one for the
 * level part and one for the shape part.
 *
 * <p>Sources, transformations and detunes have numbers from 1, in the order of
 * the file. Source 0 is copy from frame, and transformation 0 the identity.
 * Names are for the reports of the tools.
 */
public final class Json {

    /** The value of the {@code format} key. */
    public static final String FORMAT = "ymxs";

    /** The newest version that can be read. {@link #version} is the one that
     *  is written. */
    public static final int VERSION = 17;

    /** From this version a mapping can have the columns {@code level} and
     *  {@code shape} (6.7). Each constant from here to {@link #SEVERAL} is
     *  the version in which something changed. Reading a file of another
     *  version is described in 2.4. */
    public static final int PITCH_PARTS = 17;

    /** From this version a tune can have scales and detunes, a timer can have
     *  the columns {@code note} and {@code detune}, and there are the targets
     *  {@code pitchToneA} to {@code pitchToneC} and {@code pitchBuzzer}, 31
     *  to 34. A multi with one of these is written in it, unless it has a
     *  level part or a shape part (2.1). */
    public static final int PITCHES = 16;

    /** From this version a timer has one column {@code claimRestore} (6.1).
     *  A multi without pitches is written in it (2.1). */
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

    /** The version that {@code multi} is written in (2.1): 17 where a tune
     *  has a level part or a shape part, 16 where one has a scale, a detune, a
     *  note or a pitch target, and otherwise 15. The CSV writer uses it
     *  too. */
    public static int version(Multi multi) {
        if (multi.tunes().stream().anyMatch(Tunes::mapsPitches)) {
            return PITCH_PARTS;
        }
        return multi.tunes().stream().anyMatch(Tunes::pitches) ? PITCHES : ONE_COLUMN;
    }

    /** {@code multi} as a JSON tree. */
    public static JsonNode of(Multi multi) {
        ObjectNode out = MAKE.objectNode();
        out.put("format", FORMAT);
        out.put("version", version(multi));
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
            // 4.2: a row of one value is a number, and a row of more an array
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
        // in the order of their numbers (3.4, SPEC.md 1.9)
        ArrayNode mapped = out.putArray("transformations");
        for (Transformation transformation : tune.transformations()) {
            entries(mapped, transformation.name(), transformation.entries());
        }
        // 3.9, 3.10: these are left out where the tune does not have them
        scale(out, "toneScale", tune.toneScale());
        scale(out, "buzzerScale", tune.buzzerScale());
        if (!tune.detunes().isEmpty()) {
            ArrayNode detunes = out.putArray("detunes");
            for (Detune detune : tune.detunes()) {
                entries(detunes, detune.name(), detune.entries());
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

    /** Writes a transformation or a detune: a name and a list of entries (3.7,
     *  3.10). */
    private static void entries(ArrayNode out, String name, List<Integer> entries) {
        ObjectNode one = out.addObject();
        one.put("name", name);
        ArrayNode written = one.putArray("entries");
        for (int entry : entries) {
            written.add(entry);
        }
    }

    /** Writes a scale, unless the tune does not have it (3.9). */
    private static void scale(ObjectNode out, String key, Optional<Scale> scale) {
        scale.ifPresent(one -> {
            ObjectNode written = out.putObject(key);
            written.put("period", one.period());
            written.put("octave", one.octave());
        });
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
            String named = key + " " + name(voice);
            List<JsonNode> cells = cells(column, count, named, runs);
            for (int at = 0; at < count; at++) {
                cell.read(voice, at, whole(cells.get(at), named, "row", at));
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
            "timerReset", "placeReset", "deferred", "mapping", "first", "last", "note",
            "detune", "stop", "claimRestore");

    /** The index of {@code claimRestore} in {@link #COLUMNS}. */
    static final int CLAIM_RESTORE = COLUMNS.indexOf("claimRestore");

    /** The index of {@code mapping} in {@link #COLUMNS}. */
    private static final int MAPPING = COLUMNS.indexOf("mapping");

    /** The names of the level part and the shape part in {@code mapping}
     *  (6.7). The CSV form uses them too. */
    static final String LEVEL = "level";
    static final String SHAPE = "shape";

    /** Writes the object of one timer, unless no row uses the timer. Only the
     *  columns that some row sets are written (6.3), and {@code mapping} only
     *  has the parts that some row sets (6.7). */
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
        column(parts, LEVEL, rows, row -> part(row.operations().get(timer),
                Change::levelPart));
        column(parts, SHAPE, rows, row -> part(row.operations().get(timer),
                Change::shapePart));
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

    /** The level part or the shape part that an operation sets, or null. */
    private static @Nullable Integer part(@Nullable Operation effect,
                                          Function<Change, OptionalInt> part) {
        Change change = effect instanceof Start start ? start.change()
                : effect instanceof Change one ? one : null;
        OptionalInt number = change == null ? OptionalInt.empty() : part.apply(change);
        return number.isPresent() ? number.getAsInt() : null;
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
                out.set(12, flag(true));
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
        change.note().ifPresent(note -> out.set(10, note));
        change.detune().ifPresent(detune -> out.set(11, detune));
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

    /** The error of a timer column that this version of the file cannot have,
     *  or null (2.4): one for claims and restores, and then {@code note} or
     *  {@code detune}. {@code has} tells whether the timer has a column. The
     *  CSV reader uses it too. */
    static @Nullable String columnError(Predicate<String> has, Timer timer, int version) {
        String claim = claimError(has, timer, version);
        if (claim != null || version >= PITCHES) {
            return claim;
        }
        for (String column : List.of("note", "detune")) {
            if (has.test(column)) {
                return "timer" + timer.name() + " " + column + ", and version " + version
                        + " has no " + column + "s";
            }
        }
        return null;
    }

    private static @Nullable String claimError(Predicate<String> has, Timer timer,
                                               int version) {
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
            // escaped as in 9.7, so that the message is one line
            String shown = tree.get("format").toString();
            throw new IllegalArgumentException("a tree of "
                    + shown.substring(1, shown.length() - 1) + ", and this reads " + FORMAT);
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
                    values.add(whole(value, reported, "row", at));
                }
                rows.add(List.copyOf(values));
            } else {
                rows.add(List.of(whole(row, reported, "row", at)));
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
     * Reads the transformations or the detunes, each in the order of 7.1 step
     * 6. This checks only that the entries are whole numbers. Their number and
     * size are checked later, with the tune.
     */
    private static <T> List<T> lists(JsonNode tree, String key,
                                     BiFunction<String, List<Integer>, T> make) {
        List<T> out = new ArrayList<>();
        for (JsonNode one : array(tree, key)) {
            JsonNode written = array(one, "entries");
            String name = text(one, "name");
            String reported = Check.named(name);
            List<Integer> entries = new ArrayList<>();
            for (int entry = 0; entry < written.size(); entry++) {
                entries.add(whole(written.get(entry), reported, "entry", entry));
            }
            out.add(make.apply(name, entries));
        }
        return out;
    }

    /** Reads the scale {@code key}, or an empty value where the tune does not
     *  have it (3.9). The size of its two numbers is checked later, with the
     *  tune. */
    private static Optional<Scale> scale(JsonNode tree, String key) {
        JsonNode scale = tree.get(key);
        if (scale == null) {
            return Optional.empty();
        }
        if (!scale.isObject()) {
            throw new IllegalArgumentException(key + " is " + kind(scale)
                    + ", and this form requires a period and an octave");
        }
        int period = number(scale, "period");
        return Optional.of(new Scale(period, number(scale, "octave")));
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
        List<Transformation> transformations = version < MAPPED ? List.of()
                : lists(tree, "transformations", Transformation::new);
        // 2.4: a file before version 16 has no scales and no detunes, and such
        // a key is skipped there
        boolean pitches = version >= PITCHES;
        Optional<Scale> toneScale = pitches ? scale(tree, "toneScale") : Optional.empty();
        Optional<Scale> buzzerScale = pitches ? scale(tree, "buzzerScale") : Optional.empty();
        List<Detune> detunes = pitches && tree.has("detunes")
                ? lists(tree, "detunes", Detune::new) : List.of();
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
                String named = name(register);
                List<JsonNode> cells = cells(column, count, named, version >= CHANGE);
                for (int at = 0; at < count; at++) {
                    int value = whole(cells.get(at), named, "row", at);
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
            // 2.4: only version 14 has claim and restore, only later ones
            // claimRestore, and only versions from 16 note and detune
            String wrong = columnError(columns::has, timer, version);
            if (wrong != null) {
                throw new IllegalArgumentException(wrong);
            }
            Columns read = new Columns(columns, timer, "Timer " + timer + "'s", count,
                    version >= CHANGE);
            if (version >= CHANGE) {
                for (int at = 0; at < count; at++) {
                    Operation effect = operation(read, at, version, claims.get(at),
                            restores.get(at));
                    if (effect != null) {
                        operations.get(at).put(timer, effect);
                    }
                }
                continue;
            }
            for (int at = 0; at < count; at++) {
                Shape shape = effect(read, at, sources, transformations, version);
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
                new Table<>(built, repeat), author, comments, toneScale, buzzerScale,
                detunes);
    }

    /** Reads the whole number at a place in a column or a list. Any other
     *  value is an error of the form. {@code named} is the column or the list
     *  in a message, {@code of} is "row" or "entry", and {@code at} is its
     *  number. The text is only made for an error, because most of a file is
     *  such numbers. */
    private static int whole(JsonNode value, String named, String of, int at) {
        if (!isWhole(value)) {
            throw new IllegalArgumentException(named + " at " + of + " " + at + " is " + value
                    + ", and this form requires a whole number");
        }
        return value.intValue();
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

    /** A column that was converted: its name in a message, and a cell for each
     *  row. */
    private record Column(String named, List<JsonNode> cells) {

        /** Reads the whole number in row {@code at}. */
        int whole(int at) {
            return Json.whole(cells.get(at), named, "row", at);
        }
    }

    /** The columns of a timer object, or of its mapping. A column is converted
     *  and checked when its first cell is read, so that errors come in the
     *  order of 7.1 step 8. */
    private static final class Columns {

        private final JsonNode object;
        private final Timer timer;
        private final String named;
        private final int rows;
        private final boolean runs;
        private final Map<String, Column> read = new HashMap<>();
        private @Nullable Columns mapping;
        private final List<Register> registers = new ArrayList<>();

        /** {@code named} is the object in a message, such as {@code Timer
         *  A's}, and {@code runs} whether a negative number is a run (1.9). */
        Columns(JsonNode object, Timer timer, String named, int rows, boolean runs) {
            this.object = object;
            this.timer = timer;
            this.named = named;
            this.rows = rows;
            this.runs = runs;
        }

        /** The column {@code key}, or null where the object does not have
         *  it. */
        private @Nullable Column column(String key) {
            Column column = read.get(key);
            if (column == null) {
                JsonNode written = object.get(key);
                if (written == null) {
                    return null;
                }
                String named = this.named + " " + key;
                column = new Column(named, cells(written, rows, named, runs));
                read.put(key, column);
            }
            return column;
        }

        /** The column {@code key}, which a timer up to version 12 must
         *  have. */
        Column present(String key) {
            Column column = column(key);
            if (column == null) {
                throw new IllegalArgumentException("Timer " + timer + " has no \"" + key
                        + "\" column");
            }
            return column;
        }

        /** Reads a whole number from a column that the timer must have. */
        int required(String key, int at) {
            return present(key).whole(at);
        }

        /** Reads a whole number, or {@link #NONE} where the object has no such
         *  column. */
        int cell(String key, int at) {
            Column column = column(key);
            return column == null ? NONE : column.whole(at);
        }

        /** Reads a flag, 1 or {@link #NONE} (6.1). */
        int flag(String key, int at) {
            int value = cell(key, at);
            if (value != 1 && value != NONE) {
                throw new IllegalArgumentException("timer" + timer + " " + key + " at row "
                        + at + " is " + value + ", and " + key + " is 1 or " + NONE);
            }
            return value;
        }

        /** The mapping that row {@code at} sets: the number of a
         *  transformation for each register it lists (6.7). */
        Map<Register, Integer> parts(int at) {
            Map<Register, Integer> out = new EnumMap<>(Register.class);
            Columns parts = mapping();
            for (Register register : registers) {
                int part = parts == null ? NONE : parts.cell(name(register), at);
                if (part != NONE) {
                    out.put(register, part);
                }
            }
            return out;
        }

        /** The part {@link #LEVEL} or {@link #SHAPE} that row {@code at} sets,
         *  or {@link #NONE} (6.7). */
        int part(String key, int at) {
            Columns parts = mapping();
            return parts == null ? NONE : parts.cell(key, at);
        }

        /** The columns of the mapping, or null where the timer has none. */
        private @Nullable Columns mapping() {
            JsonNode written = object.get("mapping");
            if (mapping != null || written == null) {
                return mapping;
            }
            String named = this.named + " mapping";
            if (!written.isObject()) {
                throw new IllegalArgumentException(named + " is " + kind(written)
                        + ", and this form requires a column a register");
            }
            for (Register register : Register.values()) {
                if (written.has(name(register))) {
                    registers.add(register);
                }
            }
            mapping = new Columns(written, timer, named, rows, runs);
            return mapping;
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
        if (version < PITCHES && number > 30) {
            throw new IllegalArgumentException("target " + number + ", and version "
                    + version + " reaches 0 to 30");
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
    private static @Nullable Shape effect(Columns columns, int at, List<Source> sources,
                                          List<Transformation> transformations,
                                          int version) {
        int shape = columns.required("shape", at);
        if (shape == NONE) {
            return null;
        }
        return switch (shape) {
            case START -> {
                int source = columns.required("source", at);
                // from version 9 a source of 0 is copy from frame (2.4,
                // SPEC.md 3.8)
                boolean copy = source == 0 && version >= FRAME;
                if (!copy && (source < 1 || source > sources.size())) {
                    throw new IllegalArgumentException("row " + at + " starts source "
                            + source + ", and the tune runs " + sources.size());
                }
                Target target = target(columns.required("target", at), version);
                Prescaler prescaler = Chip.prescaler(columns.required("prescaler", at));
                int count = columns.required("count", at);
                boolean timerReset = columns.required("timerReset", at) == 1;
                boolean placeReset = columns.required("placeReset", at) == 1;
                boolean deferred = version >= DEFERRED
                        && columns.required("deferred", at) == 1;
                List<Integer> parts = version >= MAPPED
                        ? mapping(columns, at, transformations) : List.of();
                if (copy) {
                    yield new Begin(Tunes.FRAME, target, prescaler, count, timerReset,
                            placeReset, deferred, parts, cut(columns, at));
                }
                Source started = sources.get(source - 1);
                Cut cut = version >= CUT ? cut(columns, at) : Tunes.whole(started);
                fits(started, target);
                yield new Begin(source, target, prescaler, count, timerReset, placeReset,
                        deferred, parts, cut);
            }
            case RETUNE -> new Other(Tunes.retune(
                    Chip.prescaler(columns.required("prescaler", at)),
                    columns.required("count", at),
                    columns.required("timerReset", at) == 1,
                    columns.required("placeReset", at) == 1));
            case STOP -> new Other(Tunes.STOP);
            case REMAP -> {
                if (version < MAPPED) {
                    throw shape(at, shape, columns.timer, version);
                }
                yield new Remap(mapping(columns, at, transformations));
            }
            case RECUT -> {
                if (version < CUT) {
                    throw shape(at, shape, columns.timer, version);
                }
                yield new Other(Tunes.recut(cut(columns, at)));
            }
            default -> throw shape(at, shape, columns.timer, version);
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
    private static @Nullable Operation operation(Columns columns, int at, int version,
                                                 Set<Timer> claims, Set<Timer> restores) {
        Timer timer = columns.timer;
        int source = columns.cell("source", at);
        int target = columns.cell("target", at);
        @Nullable Target targets = target == NONE ? null : target(target, version);
        int divides = columns.cell("prescaler", at);
        Optional<Prescaler> prescaler = divides == NONE ? Optional.empty()
                : Optional.of(Chip.prescaler(divides));
        int count = columns.cell("count", at);
        int timerReset = columns.flag("timerReset", at);
        int placeReset = columns.flag("placeReset", at);
        int deferred = columns.flag("deferred", at);
        Map<Register, Integer> mapping = columns.parts(at);
        int levelPart = version < PITCH_PARTS ? NONE : columns.part(LEVEL, at);
        int shapePart = version < PITCH_PARTS ? NONE : columns.part(SHAPE, at);
        int first = columns.cell("first", at);
        int last = columns.cell("last", at);
        int note = columns.cell("note", at);
        int detune = columns.cell("detune", at);
        int stop = columns.flag("stop", at);
        if (version < ONE_COLUMN) {
            if (columns.flag("claim", at) != NONE) {
                claims.add(timer);
            }
            if (columns.flag("restore", at) != NONE) {
                restores.add(timer);
            }
        } else {
            int cell = columns.cell("claimRestore", at);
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
                !mapping.isEmpty() || levelPart != NONE || shapePart != NONE, first != NONE,
                last != NONE, note != NONE, detune != NONE);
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
        Change change = new Change(prescaler, value(count), mapping,
                first == NONE ? Optional.empty() : Optional.of(new Cut(first, last)),
                value(note), value(detune), value(levelPart), value(shapePart),
                timerReset != NONE, placeReset != NONE);
        if (source == NONE) {
            return change;
        }
        return new Start(source, Optional.ofNullable(targets), deferred != NONE, change);
    }

    /** The value of a cell, which is empty for {@link #NONE}. */
    private static OptionalInt value(int cell) {
        return cell == NONE ? OptionalInt.empty() : OptionalInt.of(cell);
    }

    /** The message for a cut with only a first row, or with only a last one
     *  (6.4). The CSV reader uses it too. */
    static String half(int at, Timer timer, boolean first) {
        String set = first ? "first" : "last";
        String other = first ? "last" : "first";
        return "row " + at + " sets " + set + " on Timer " + timer + " without " + other
                + ", and a cut is the two together";
    }

    /** Reads the first and last row of a cut, up to version 12. Rows outside
     *  the source are found later, with the tune (6.6). */
    private static Cut cut(Columns columns, int at) {
        int first = columns.required("first", at);
        return new Cut(first, columns.required("last", at));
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
     * (6.8). It is 0 for the identity in every part, or an array with a part
     * for each register. An array with only identities is an error, as it must
     * be written as 0.
     */
    private static List<Integer> mapping(Columns columns, int at,
                                         List<Transformation> transformations) {
        Timer timer = columns.timer;
        JsonNode value = columns.present("mapping").cells().get(at);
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

    // -------------------------------------------------------------- both

    /** The key of a register: {@code r0} to {@code r13}. */
    public static String name(Register register) {
        return "r" + Chip.number(register);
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
