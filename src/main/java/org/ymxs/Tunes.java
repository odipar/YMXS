package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Connection;
import org.ymxs.YMXS.CopyFromFrame;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Identity;
import org.ymxs.YMXS.Mapping;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.OneConnection;
import org.ymxs.YMXS.OneTarget;
import org.ymxs.YMXS.Pair;
import org.ymxs.YMXS.Part;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.SetBuzzer;
import org.ymxs.YMXS.SetEnvelope;
import org.ymxs.YMXS.SetNoise;
import org.ymxs.YMXS.SetRegister;
import org.ymxs.YMXS.SetTone;
import org.ymxs.YMXS.SyncTone;
import org.ymxs.YMXS.SetVoice;
import org.ymxs.YMXS.Single;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.ThreeConnection;
import org.ymxs.YMXS.ThreeTarget;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Triple;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.TwoConnection;
import org.ymxs.YMXS.TwoTarget;
import org.ymxs.YMXS.Voice;

/**
 * What is read off a structure, read rather than stored. Every function
 * here is pure: it reads a structure and returns a value, leaving its
 * argument unchanged.
 *
 * <p>Each reads a sealed interface by pattern matching over every shape,
 * so a shape added to {@link YMXS} stops this compiling until it is read
 * here. An added shape is therefore a change to the specification rather
 * than a value that appears in a file.
 */
public final class Tunes {

    /** The stop, the same for every timer and every row. */
    public static final Stop STOP = new Stop();

    /** The part that writes each value as it is (SPEC.md 3.6.2). */
    public static final Identity IDENTITY = new Identity();

    /** The mapping of no parts, the identity in every part (SPEC.md
     *  3.6.3). */
    public static final Mapping NO_PARTS = new Mapping(List.of());

    /** An empty row. A player advancing over it leaves every register as it
     *  is and
     *  moves no timer. */
    public static final Row EMPTY = new Row(Map.of(), Map.of(), Set.of(), Map.of());

    private Tunes() {
    }

    // ------------------------------------------------------------ a table

    /** How many rows the table has. */
    public static int size(Table<?> table) {
        return table.rows().size();
    }

    /** A table that repeats to {@code repeat}. */
    public static <T> Table<T> repeating(List<T> rows, int repeat) {
        return new Table<>(rows, OptionalInt.of(repeat));
    }

    /** A table that plays once. */
    public static <T> Table<T> once(List<T> rows) {
        return new Table<>(rows, OptionalInt.empty());
    }

    /** A row that sets these registers and leaves every effect alone. */
    public static Row row(Map<Register, Integer> registers) {
        return new Row(registers, Map.of(), Set.of(), Map.of());
    }

    /**
     * The operations this row performs, in the order the timers are declared.
     *
     * <p>A row is built on a plain map, whose iteration order belongs to
     * the caller rather than the row. A form that writes one row twice
     * must write it identically both times, and reads the row through
     * this.
     */
    public static Map<Timer, Operation> operations(Row row) {
        Map<Timer, Operation> out = new LinkedHashMap<>();
        for (Timer timer : Timer.values()) {
            Operation operation = row.operations().get(timer);
            if (operation != null) {
                out.put(timer, operation);
            }
        }
        return out;
    }

    /** The registers this row sets, in the order they are declared. */
    public static Map<Register, Integer> registers(Row row) {
        Map<Register, Integer> out = new LinkedHashMap<>();
        for (Register register : Register.values()) {
            Integer value = row.registers().get(register);
            if (value != null) {
                out.put(register, value);
            }
        }
        return out;
    }

    /** The most steps of a sync length, which is 1 to this (SPEC.md 1.6,
     *  1.11). */
    public static final int MOST_STEPS = 16;

    /** The sync length of a voice at this row: its entry in {@code
     *  syncSteps}, and 1 where the row leaves the voice out (SPEC.md
     *  1.6). */
    public static int steps(Row row, Voice voice) {
        Integer steps = row.syncSteps().get(voice);
        return steps == null ? 1 : steps;
    }

    /** Whether the row sets no register and leaves every effect alone. */
    public static boolean isEmpty(Row row) {
        return row.registers().isEmpty() && row.operations().isEmpty();
    }

    // ------------------------------------------------------------- a tune

    /** The rows, one a frame. */
    public static List<Row> rows(Tune tune) {
        return tune.table().rows();
    }

    /**
     * The sources this tune runs: the ones its rows start, in first-start
     * order. Only a source started by some row belongs to the tune, so
     * this is the complete list. Copy from frame is outside it (SPEC.md
     * 1.9).
     */
    public static List<Source> sources(Tune tune) {
        List<Source> out = new ArrayList<>();
        for (Row row : rows(tune)) {
            for (Operation effect : operations(row).values()) {
                if (effect instanceof Start start) {
                    Source source = source(start.connection());
                    if (source != null && !out.contains(source)) {
                        out.add(source);
                    }
                }
            }
        }
        return out;
    }

    /** The number a form writes for the source of {@code connection}: 0
     *  for copy from frame, and otherwise the index of its source in
     *  {@code sources}, the sources of the tune, plus 1. */
    public static int number(List<Source> sources, Connection connection) {
        Source source = source(connection);
        return source == null ? 0 : sources.indexOf(source) + 1;
    }

    /** The number a form writes for {@code source}, 1 upward.
     *
     * @throws IllegalArgumentException where no row of the tune starts it
     */
    public static int number(Tune tune, Source source) {
        int at = sources(tune).indexOf(source);
        if (at < 0) {
            throw new IllegalArgumentException("no row of this tune starts that source");
        }
        return at + 1;
    }

    /** Source {@code number}, 1 upward.
     *
     * @throws IllegalArgumentException where the tune runs no such source
     */
    public static Source source(Tune tune, int number) {
        List<Source> all = sources(tune);
        if (number < 1 || number > all.size()) {
            throw new IllegalArgumentException("no source " + number + ": the tune runs "
                    + all.size());
        }
        return all.get(number - 1);
    }

    /**
     * Unique transformations in order of first use (SPEC.md 1.9). Scan
     * rows from first to last, timers A to D, then mapping parts in
     * order. Append a transformation on its first occurrence. Identity
     * parts are excluded.
     */
    public static List<Transformation> transformations(Tune tune) {
        List<Transformation> out = new ArrayList<>();
        for (Row row : rows(tune)) {
            for (Operation effect : operations(row).values()) {
                Mapping mapping = mapping(effect);
                if (mapping == null) {
                    continue;
                }
                for (Part part : mapping.parts()) {
                    if (part instanceof Transformation transformation
                            && !out.contains(transformation)) {
                        out.add(transformation);
                    }
                }
            }
        }
        return out;
    }

    /**
     * The part's number in the supplied list: 0 for identity, otherwise
     * the transformation's index plus one.
     *
     * @throws IllegalArgumentException if the list lacks the
     * transformation
     */
    public static int number(List<Transformation> transformations, Part part) {
        return switch (part) {
            case Identity ignored -> 0;
            case Transformation transformation -> {
                int at = transformations.indexOf(transformation);
                if (at < 0) {
                    throw new IllegalArgumentException("no row of this tune maps through "
                            + transformation.name());
                }
                yield at + 1;
            }
        };
    }

    /** The timers this tune claims: every timer a row starts a source on.
     *  A player claims them before the first row, and a tune that leaves
     *  Timer C alone can be hosted from the operating system's 200 Hz
     *  clock. */
    public static Set<Timer> timers(Tune tune) {
        Set<Timer> claimed = EnumSet.noneOf(Timer.class);
        for (Row row : rows(tune)) {
            for (var one : operations(row).entrySet()) {
                if (one.getValue() instanceof Start) {
                    claimed.add(one.getKey());
                }
            }
        }
        return claimed;
    }

    // ------------------------------------------------------------ a multi

    /** A multi of one tune. */
    public static Multi multi(Tune tune) {
        return new Multi(List.of(tune));
    }

    /** Tune {@code number}, 1 upward, the number a host selects.
     *
     * @throws IllegalArgumentException where the multi has no such tune
     */
    public static Tune tune(Multi multi, int number) {
        if (number < 1 || number > multi.tunes().size()) {
            throw new IllegalArgumentException("no tune " + number + ": the multi has "
                    + multi.tunes().size());
        }
        return multi.tunes().get(number - 1);
    }

    // ----------------------------------------------------------- a target

    /** The target that writes {@code register}. */
    public static OneTarget setting(Register register) {
        return new SetRegister(register);
    }

    /**
     * The registers this target writes, in mapped-value order. The list
     * length is the target width.
     */
    public static List<Register> registers(Target target) {
        return switch (target) {
            case SetRegister set -> List.of(set.register());
            case SetTone tone -> List.of(Chip.fine(tone.voice()), Chip.coarse(tone.voice()));
            case SyncTone sync -> List.of(Chip.fine(sync.voice()), Chip.coarse(sync.voice()));
            case SetNoise noise -> List.of(Register.R6, Chip.volume(noise.voice()));
            case SetEnvelope ignored -> List.of(Register.R11, Register.R12);
            case SetVoice voice -> List.of(Chip.fine(voice.voice()),
                    Chip.coarse(voice.voice()), Chip.volume(voice.voice()));
            case SetBuzzer ignored -> List.of(Register.R11, Register.R12, Register.R13);
        };
    }

    /** The target numbered {@code number}.
     *
     * @throws IllegalArgumentException where this version defines none
     */
    public static Target target(int number) {
        if (number >= 0 && number <= 13) {
            return new SetRegister(Chip.register(number));
        }
        return switch (number) {
            case 14, 15, 16 -> new SetTone(voice(number - 14));
            case 17, 18, 19 -> new SetVoice(voice(number - 17));
            case 20 -> new SetEnvelope();
            case 21 -> new SetBuzzer();
            case 22, 23, 24 -> new SetNoise(voice(number - 22));
            case 25, 26, 27 -> new SyncTone(voice(number - 25));
            default -> throw new IllegalArgumentException("no target " + number
                    + ": a tune reaches 0 to 27");
        };
    }

    /** The target of one register numbered {@code number}, 0 to 13, which
     *  a form of version 3 reads.
     *
     * @throws IllegalArgumentException where this version defines none of
     *     one register
     */
    public static OneTarget oneTarget(int number) {
        return new SetRegister(Chip.register(number));
    }

    private static Voice voice(int at) {
        return Voice.values()[at];
    }

    /** The number of this target, within the 0 to 127 the format
     *  reserves. */
    public static int number(Target target) {
        return switch (target) {
            case SetRegister set -> Chip.number(set.register());
            case SetTone tone -> 14 + tone.voice().ordinal();
            case SetVoice voice -> 17 + voice.voice().ordinal();
            case SetEnvelope ignored -> 20;
            case SetBuzzer ignored -> 21;
            case SetNoise noise -> 22 + noise.voice().ordinal();
            case SyncTone sync -> 25 + sync.voice().ordinal();
        };
    }

    /** The name of this target: {@code setR0} to {@code setR13},
     *  {@code setToneA} to {@code setNoiseC} for the targets of several
     *  registers, and {@code syncToneA} to {@code syncToneC} for the
     *  targets of a sync. */
    public static String name(Target target) {
        return switch (target) {
            case SetRegister set -> "set" + set.register();
            case SetTone tone -> "setTone" + tone.voice();
            case SetVoice voice -> "setVoice" + voice.voice();
            case SetEnvelope ignored -> "setEnvelope";
            case SetBuzzer ignored -> "setBuzzer";
            case SetNoise noise -> "setNoise" + noise.voice();
            case SyncTone sync -> "syncTone" + sync.voice();
        };
    }

    /** The values one row of a source has for this target. */
    public static int columns(Target target) {
        return registers(target).size();
    }

    /**
     * The maximum mapped value for each target register, in register
     * order. Source lookup keys may be larger.
     */
    public static List<Integer> mosts(Target target) {
        return registers(target).stream().map(Chip::most).toList();
    }

    // ----------------------------------------------------------- a source

    /** The source name. It appears in the tools' reports, and in no part
     *  of what a player reads. */
    public static String name(Source source) {
        return switch (source) {
            case Single single -> single.name();
            case Pair pair -> pair.name();
            case Triple triple -> triple.name();
        };
    }

    /**
     * Raw source rows and their repeat row, with each row represented
     * as a list. These are values before the effect's mapping; a
     * transformation interprets them as lookup keys.
     */
    public static Table<List<Integer>> rows(Source source) {
        return switch (source) {
            case Single single -> new Table<>(
                    single.table().rows().stream().map(List::of).toList(),
                    single.table().repeat());
            case Pair pair -> new Table<>(pair.table().rows().stream()
                    .map(row -> List.of(row.first(), row.second())).toList(),
                    pair.table().repeat());
            case Triple triple -> new Table<>(triple.table().rows().stream()
                    .map(row -> List.of(row.first(), row.second(), row.third())).toList(),
                    triple.table().repeat());
        };
    }

    /** The values of a source of one value a row.
     *
     * @throws IllegalArgumentException where the source has more a row
     */
    public static List<Integer> values(Source source) {
        if (source instanceof Single single) {
            return single.table().rows();
        }
        throw new IllegalArgumentException(name(source) + " has "
                + columns(source) + " values a row");
    }

    /** How many rows the source has. */
    public static int size(Source source) {
        return switch (source) {
            case Single single -> size(single.table());
            case Pair pair -> size(pair.table());
            case Triple triple -> size(triple.table());
        };
    }

    /** The cut of the whole table of {@code source}, rows 0 to R - 1 of its
     *  R rows (SPEC.md 3.7.1). A reader of a file of version 7 or before
     *  reads every start with this cut. */
    public static Cut whole(Source source) {
        return new Cut(0, size(source) - 1);
    }

    /** The rows a cut reads, its last row less its first plus 1, which
     *  the reckoning of a source that plays once reads (SPEC.md 6.4). */
    public static int size(Cut cut) {
        return cut.last() - cut.first() + 1;
    }

    /** The values in one row. */
    public static int columns(Source source) {
        return switch (source) {
            case Single ignored -> 1;
            case Pair ignored -> 2;
            case Triple ignored -> 3;
        };
    }

    /** A source of one value a row that repeats to {@code repeat}. */
    public static Single repeating(String name, List<Integer> values, int repeat) {
        return new Single(name, repeating(values, repeat));
    }

    /** A source of one value a row that plays once and stops its timer. */
    public static Single once(String name, List<Integer> values) {
        return new Single(name, once(values));
    }

    // ----------------------------------------------------------- an effect

    /** The mapping a start or a change has, or null where it has none: a
     *  stop has none, and a start or a change without one leaves the
     *  mapping the timer keeps (SPEC.md 1.7). */
    public static @Nullable Mapping mapping(Operation effect) {
        return switch (effect) {
            case Start start -> start.change().mapping().orElse(null);
            case Change change -> change.mapping().orElse(null);
            case Stop ignored -> null;
        };
    }

    /** The cut a start or a change has, or null where it has none: a stop
     *  has none, a start without one reads the whole table of its source,
     *  and a change without one leaves the cut of the running effect. */
    public static @Nullable Cut cut(Operation effect) {
        return switch (effect) {
            case Start start -> start.change().cut().orElse(null);
            case Change change -> change.cut().orElse(null);
            case Stop ignored -> null;
        };
    }

    /** The cut of a start: the cut it has, or the whole table of its
     *  source where it has none (SPEC.md 1.7, 3.7.1). */
    public static Cut cut(Start start) {
        return start.change().cut().orElseGet(() -> whole(start.connection()));
    }

    /**
     * The values a timer keeps: a prescaler, a count and a mapping (SPEC.md
     * 1.7). Before the first frame a timer keeps {@link #NONE}. At its
     * frame each start and each change sets the fields it has, deferred or
     * not, on a running timer or an idle one; a stop and the wrap leave
     * them as they are.
     */
    public record Kept(Optional<Prescaler> prescaler, OptionalInt count, Mapping mapping) {

        /** The values of a timer before the first frame: no prescaler, no
         *  count, and the mapping of no parts. */
        public static final Kept NONE = new Kept(Optional.empty(), OptionalInt.empty(),
                new Mapping(List.of()));

        /** The values the timer keeps after {@code operation} on it. */
        public Kept after(Operation operation) {
            return switch (operation) {
                case Start start -> after(start.change());
                case Change change -> new Kept(
                        change.prescaler().isPresent() ? change.prescaler() : prescaler,
                        change.count().isPresent() ? change.count() : count,
                        change.mapping().orElse(mapping));
                case Stop ignored -> this;
            };
        }
    }

    /** The values each timer keeps after each row of {@code rows}, in row
     *  order from row 0, the first pass: entry N has the values of every
     *  timer after the operations of row N (SPEC.md 1.7). */
    public static List<Map<Timer, Kept>> kept(List<Row> rows) {
        List<Map<Timer, Kept>> out = new ArrayList<>();
        Map<Timer, Kept> now = new EnumMap<>(Timer.class);
        for (Timer timer : Timer.values()) {
            now.put(timer, Kept.NONE);
        }
        for (Row row : rows) {
            for (Map.Entry<Timer, Operation> one : row.operations().entrySet()) {
                now.put(one.getKey(), now.getOrDefault(one.getKey(), Kept.NONE)
                        .after(one.getValue()));
            }
            out.add(new EnumMap<>(now));
        }
        return out;
    }

    // ------------------------------------------------------- a connection

    /** The target of a connection of any width. */
    public static Target target(Connection connection) {
        return switch (connection) {
            case OneConnection one -> one.target();
            case TwoConnection two -> two.target();
            case ThreeConnection three -> three.target();
            case CopyFromFrame copy -> copy.target();
        };
    }

    /** The source of a connection of any width, or null for copy from
     *  frame, whose row is the frame values (SPEC.md 3.8). */
    public static @Nullable Source source(Connection connection) {
        return switch (connection) {
            case OneConnection one -> one.source();
            case TwoConnection two -> two.source();
            case ThreeConnection three -> three.source();
            case CopyFromFrame ignored -> null;
        };
    }

    /** The rows of the source of {@code connection}: 1 for copy from frame,
     *  a source of one row (SPEC.md 3.8.2). */
    public static int size(Connection connection) {
        Source source = source(connection);
        return source == null ? 1 : size(source);
    }

    /** Whether the source of {@code connection} repeats: copy from frame
     *  repeats to row 0 (SPEC.md 3.8.2). */
    public static boolean repeats(Connection connection) {
        Source source = source(connection);
        return source == null || rows(source).repeat().isPresent();
    }

    /** The cut of the whole table of the source of {@code connection}
     *  (SPEC.md 3.7.1), rows 0 to 0 for copy from frame. */
    public static Cut whole(Connection connection) {
        return new Cut(0, size(connection) - 1);
    }

    /** The connection of {@code source} to {@code target}, the record of
     *  the width they share.
     *
     * @throws IllegalArgumentException where the source has other values
     *     a row than the target reads
     */
    private static Connection connection(Target target, Source source) {
        if (target instanceof OneTarget one && source instanceof Single single) {
            return new OneConnection(one, single);
        }
        if (target instanceof TwoTarget two && source instanceof Pair pair) {
            return new TwoConnection(two, pair);
        }
        if (target instanceof ThreeTarget three && source instanceof Triple triple) {
            return new ThreeConnection(three, triple);
        }
        throw new IllegalArgumentException("a source of " + columns(source)
                + " values a row on " + name(target) + ", which reads "
                + columns(target));
    }

    // ---------------------------------------------------------- a mapping

    /**
     * Builds a mapping in source-value order. Without parts, every
     * value uses identity. Otherwise, the target width determines the
     * required part count.
     */
    public static Mapping mapping(Part... parts) {
        return new Mapping(List.of(parts));
    }

    /**
     * Expands an empty mapping to {@code width} identity parts. A
     * nonempty mapping returns its parts unchanged; the caller checks
     * that the part count fits the target.
     */
    public static List<Part> parts(Mapping mapping, int width) {
        if (!mapping.parts().isEmpty()) {
            return mapping.parts();
        }
        List<Part> out = new ArrayList<>();
        for (int at = 0; at < width; at++) {
            out.add(IDENTITY);
        }
        return out;
    }

    /**
     * Whether every part is identity, including an empty mapping. JSON
     * and CSV encode such a mapping as 0. A transformation whose
     * entries equal their keys is still a lookup.
     */
    public static boolean isIdentity(Mapping mapping) {
        return mapping.parts().stream().allMatch(part -> part instanceof Identity);
    }

    /**
     * Applies one part: identity returns {@code value}; a
     * transformation returns its entry at that key. This function
     * leaves validation to the caller.
     *
     * @throws IndexOutOfBoundsException if a transformation lacks that
     * key
     */
    public static int written(Part part, int value) {
        return switch (part) {
            case Identity ignored -> value;
            case Transformation transformation -> transformation.entries().get(value);
        };
    }

    /** The start of {@code source} on {@code target} through
     *  {@code mapping} under {@code cut}, its connection the record of the
     *  width they share, setting every field. A reader of a form builds a
     *  start this way, where the two come off text; code that names the
     *  shapes builds the record.
     *
     * @throws IllegalArgumentException where the source has other values
     *     a row than the target reads
     */
    public static Start starting(Target target, Source source, Prescaler prescaler,
            int count, boolean timerReset, boolean placeReset, boolean deferred,
            Mapping mapping, Cut cut) {
        return new Start(connection(target, source), deferred,
                every(prescaler, count, timerReset, placeReset, mapping, cut));
    }

    /** The start of {@code source} on {@code target} with the fields of
     *  {@code change}, its connection the record of the width they share. A
     *  reader of a form of version 13 builds a start this way.
     *
     * @throws IllegalArgumentException where the source has other values
     *     a row than the target reads
     */
    public static Start starting(Target target, Source source, boolean deferred,
            Change change) {
        return new Start(connection(target, source), deferred, change);
    }

    /** The start of copy from frame on {@code target} through {@code
     *  mapping} under {@code cut} (SPEC.md 3.8), setting every field. A
     *  reader of a form builds a start of source 0 this way. */
    public static Start copying(Target target, Prescaler prescaler, int count,
            boolean timerReset, boolean placeReset, boolean deferred, Mapping mapping,
            Cut cut) {
        return new Start(new CopyFromFrame(target), deferred,
                every(prescaler, count, timerReset, placeReset, mapping, cut));
    }

    /** The change of every field: the prescaler, the count, the mapping and
     *  the cut, with the two resets. */
    private static Change every(Prescaler prescaler, int count, boolean timerReset,
            boolean placeReset, Mapping mapping, Cut cut) {
        return new Change(Optional.of(prescaler), OptionalInt.of(count), Optional.of(mapping),
                Optional.of(cut), timerReset, placeReset);
    }

    /** The start of a connection at the prescaler, the count and the resets
     *  of {@code rate}, through {@code mapping}, under the whole table of its
     *  source (SPEC.md 3.7.1): a start that sets every field. */
    public static Start start(Connection connection, Change rate, boolean deferred,
            Mapping mapping) {
        return new Start(connection, deferred, new Change(rate.prescaler(), rate.count(),
                Optional.of(mapping), Optional.of(whole(connection)), rate.timerReset(),
                rate.placeReset()));
    }

    /** A struck note: the source from its first row, the timer from a
     *  whole period, at the row, through the mapping of no parts, under
     *  the whole table. */
    public static Start struck(OneTarget target, Single source, Prescaler prescaler,
            int count) {
        return start(new OneConnection(target, source),
                retune(prescaler, count, true, true), false, NO_PARTS);
    }

    /** A change of the prescaler and the count with its two resets, as a
     *  retune of a file of version 12 reads. */
    public static Change retune(Prescaler prescaler, int count, boolean timerReset,
            boolean placeReset) {
        return new Change(Optional.of(prescaler), OptionalInt.of(count), Optional.empty(),
                Optional.empty(), timerReset, placeReset);
    }

    /** A change of the mapping, both resets clear, as a remap of a file of
     *  version 12 reads. */
    public static Change remap(Mapping mapping) {
        return new Change(Optional.empty(), OptionalInt.empty(), Optional.of(mapping),
                Optional.empty(), false, false);
    }

    /** A change of the cut, both resets clear, as a recut of a file of
     *  version 12 reads. */
    public static Change recut(Cut cut) {
        return new Change(Optional.empty(), OptionalInt.empty(), Optional.empty(),
                Optional.of(cut), false, false);
    }

    /** A bend: the count changes and both resets stay clear. */
    public static Change bend(Prescaler prescaler, int count) {
        return retune(prescaler, count, false, false);
    }
}
