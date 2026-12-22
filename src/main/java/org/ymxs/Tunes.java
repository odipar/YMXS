package org.ymxs;

import java.util.ArrayList;
import java.util.Collections;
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
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.SetBuzzer;
import org.ymxs.YMXS.SetEnvelope;
import org.ymxs.YMXS.SetNoise;
import org.ymxs.YMXS.SetRegister;
import org.ymxs.YMXS.SetTone;
import org.ymxs.YMXS.SetVoice;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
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

    /** The number of the identity, the part that writes each value as it
     *  is (SPEC.md 3.6.2). */
    public static final int IDENTITY = 0;

    /** The number of copy from frame, the source of a start whose row is
     *  the frame values (SPEC.md 3.8). */
    public static final int FRAME = 0;

    /** An empty row. A player advancing over it leaves every register as it
     *  is and
     *  moves no timer. */
    public static final Row EMPTY = new Row(Map.of(), Map.of(), Set.of(), Map.of(), Set.of(), Set.of());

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
        return new Row(registers, Map.of(), Set.of(), Map.of(), Set.of(), Set.of());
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
        return ordered(row.registers());
    }

    /** The entries of a map keyed by register, in register order: the
     *  registers of a row, or the parts of a mapping. */
    public static Map<Register, Integer> ordered(Map<Register, Integer> map) {
        Map<Register, Integer> out = new LinkedHashMap<>();
        for (Register register : Register.values()) {
            Integer value = map.get(register);
            if (value != null) {
                out.put(register, value);
            }
        }
        return out;
    }

    /** The most rows of a tune, 5.8 hours at 50 Hz (SPEC.md 1.4, 1.11). */
    public static final int MOST_ROWS = 1 << 20;

    /** The most steps of a sync length, which is 1 to this (SPEC.md 1.6,
     *  1.11). */
    public static final int MOST_STEPS = 16;

    /** The sync length a voice keeps before the first row that sets it
     *  (SPEC.md 1.6). */
    public static final int FIRST_STEPS = 1;

    /** The sync length {@code voice} keeps after {@code row}, {@code
     *  before} the length it keeps before the row: the length the row sets,
     *  and {@code before} where the row leaves it (SPEC.md 1.6). */
    public static int steps(Row row, Voice voice, int before) {
        Integer steps = row.syncSteps().get(voice);
        return steps == null ? before : steps;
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

    /** Source {@code number} of the tune, 1 upward, or null for copy from
     *  frame, source 0 (SPEC.md 1.9).
     *
     * @throws IllegalArgumentException where the number is outside 0 to the
     *     sources of the tune
     */
    public static @Nullable Source source(Tune tune, int number) {
        if (!selects(tune, number)) {
            throw new IllegalArgumentException("no source " + number + ": the tune has "
                    + tune.sources().size());
        }
        return number == FRAME ? null : tune.sources().get(number - 1);
    }

    /** Whether {@code number} is the number of a source of the tune or of
     *  copy from frame: 0 to the sources of the tune (SPEC.md 1.9). */
    public static boolean selects(Tune tune, int number) {
        return number >= 0 && number <= tune.sources().size();
    }

    /** The rows of source {@code number} of the tune: 1 for copy from
     *  frame, a source of one row (SPEC.md 3.8.2). */
    public static int size(Tune tune, int number) {
        Source source = source(tune, number);
        return source == null ? 1 : size(source);
    }

    /** Whether source {@code number} of the tune repeats: copy from frame
     *  repeats to row 0 (SPEC.md 3.8.2). */
    public static boolean repeats(Tune tune, int number) {
        Source source = source(tune, number);
        return source == null || source.table().repeat().isPresent();
    }

    /** The timers of this tune (SPEC.md 1.10): every timer a row starts a
     *  source on, claims or restores. A player claims the implicit ones
     *  before the first row, and a tune that leaves Timer C alone can be
     *  hosted from the operating system's 200 Hz clock. */
    public static Set<Timer> timers(Tune tune) {
        Set<Timer> timers = explicit(tune);
        for (Row row : rows(tune)) {
            for (var one : operations(row).entrySet()) {
                if (one.getValue() instanceof Start) {
                    timers.add(one.getKey());
                }
            }
        }
        return timers;
    }

    /** The explicit timers of this tune: every timer a row claims or
     *  restores (SPEC.md 1.10). The host has each before the first frame,
     *  and the claims and the restores of the rows move it between the
     *  host and the tune (4.7). */
    public static Set<Timer> explicit(Tune tune) {
        Set<Timer> explicit = EnumSet.noneOf(Timer.class);
        for (Row row : rows(tune)) {
            explicit.addAll(row.claims());
            explicit.addAll(row.restores());
        }
        return explicit;
    }

    /** The timers {@code row} claims, in the order they are declared. */
    public static Set<Timer> claims(Row row) {
        return ordered(row.claims());
    }

    /** The timers {@code row} restores, in the order they are declared. */
    public static Set<Timer> restores(Row row) {
        return ordered(row.restores());
    }

    private static Set<Timer> ordered(Set<Timer> timers) {
        Set<Timer> out = EnumSet.noneOf(Timer.class);
        out.addAll(timers);
        return out;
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
    public static Target setting(Register register) {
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
            case SetNoise noise -> List.of(Register.R6, Chip.volume(noise.voice()));
            case SetEnvelope ignored -> List.of(Register.R11, Register.R12);
            case SetVoice voice -> List.of(Chip.fine(voice.voice()),
                    Chip.coarse(voice.voice()), Chip.volume(voice.voice()));
            case SetBuzzer ignored -> List.of(Register.R11, Register.R12, Register.R13);
        };
    }

    /** The number of the last target this version defines; a later version
     *  numbers further targets up to 127 (SPEC.md 3.1.2). */
    public static final int LAST_TARGET = 30;

    /** The target numbered {@code number}.
     *
     * @throws IllegalArgumentException where this version defines none
     */
    public static Target target(int number) {
        if (number >= 0 && number <= 13) {
            return new SetRegister(Chip.register(number));
        }
        return switch (number) {
            case 14, 15, 16 -> new SetTone(voice(number - 14), false);
            case 17, 18, 19 -> new SetVoice(voice(number - 17), false);
            case 20 -> new SetEnvelope();
            case 21 -> new SetBuzzer();
            case 22, 23, 24 -> new SetNoise(voice(number - 22));
            case 25, 26, 27 -> new SetTone(voice(number - 25), true);
            case 28, 29, 30 -> new SetVoice(voice(number - 28), true);
            default -> throw new IllegalArgumentException("no target " + number
                    + ": a tune reaches 0 to " + LAST_TARGET);
        };
    }

    private static Voice voice(int at) {
        return Voice.values()[at];
    }

    /** The number of this target, within the 0 to 127 the format
     *  reserves. */
    public static int number(Target target) {
        return switch (target) {
            case SetRegister set -> Chip.number(set.register());
            case SetTone tone -> (tone.sync() ? 25 : 14) + tone.voice().ordinal();
            case SetVoice voice -> (voice.sync() ? 28 : 17) + voice.voice().ordinal();
            case SetEnvelope ignored -> 20;
            case SetBuzzer ignored -> 21;
            case SetNoise noise -> 22 + noise.voice().ordinal();
        };
    }

    /** The name of this target: {@code setR0} to {@code setR13},
     *  {@code setToneA} to {@code setNoiseC} for the targets of several
     *  registers, and {@code syncToneA} to {@code syncVoiceC} for a tone
     *  target and a voice target with {@code sync} set. */
    public static String name(Target target) {
        return switch (target) {
            case SetRegister set -> "set" + set.register();
            case SetTone tone -> (tone.sync() ? "syncTone" : "setTone") + tone.voice();
            case SetVoice voice -> (voice.sync() ? "syncVoice" : "setVoice") + voice.voice();
            case SetEnvelope ignored -> "setEnvelope";
            case SetBuzzer ignored -> "setBuzzer";
            case SetNoise noise -> "setNoise" + noise.voice();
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

    /** The values a row of the source: those of row 0, and 1 for a source
     *  of no rows, which a form writes as a source of one value a row. */
    public static int columns(Source source) {
        List<List<Integer>> rows = source.table().rows();
        return rows.isEmpty() ? 1 : rows.get(0).size();
    }

    /** How many rows the source has. */
    public static int size(Source source) {
        return size(source.table());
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

    /** The rows of one value each, one a value of {@code values}. */
    private static List<List<Integer>> single(List<Integer> values) {
        return values.stream().map(List::of).toList();
    }

    /** A source of one value a row that repeats to {@code repeat}. */
    public static Source repeating(String name, List<Integer> values, int repeat) {
        return new Source(name, repeating(single(values), repeat));
    }

    /** A source of one value a row that plays once and stops its timer. */
    public static Source once(String name, List<Integer> values) {
        return new Source(name, once(single(values)));
    }

    // ----------------------------------------------------------- an effect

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

    /** The cut of a start of the tune: the cut it has, or the whole table
     *  of its source where it has none, rows 0 to 0 for copy from frame
     *  (SPEC.md 1.7, 3.7.1).
     *
     * @throws IllegalArgumentException where the start has no cut and its
     *     source is outside the sources of the tune
     */
    public static Cut cut(Tune tune, Start start) {
        return start.change().cut().orElseGet(() -> new Cut(0,
                size(tune, start.source()) - 1));
    }

    /** The parts the mapping of an operation lists, in register order: the
     *  parts of a start or a change, and none for a stop. */
    public static Map<Register, Integer> mapping(Operation effect) {
        return switch (effect) {
            case Start start -> ordered(start.change().mapping());
            case Change change -> ordered(change.mapping());
            case Stop ignored -> Map.of();
        };
    }

    /**
     * The values a timer keeps: a target, a prescaler, a count and a part
     * a register (SPEC.md 1.7). Before the first frame a timer keeps
     * {@link #NONE}. At its frame each start sets the target it has, and
     * each start and each change set the prescaler, the count and each
     * part they have, deferred or not, on a running timer or an idle one;
     * a stop and the wrap leave them as they are.
     */
    public record Kept(Optional<Target> target, Optional<Prescaler> prescaler,
                       OptionalInt count, Map<Register, Integer> parts) {

        /** The values of a timer before the first frame: no target, no
         *  prescaler, no count, and the identity for every register. */
        public static final Kept NONE = new Kept(Optional.empty(), Optional.empty(),
                OptionalInt.empty(), identity());

        private static Map<Register, Integer> identity() {
            Map<Register, Integer> out = new EnumMap<>(Register.class);
            for (Register register : Register.values()) {
                out.put(register, IDENTITY);
            }
            return Collections.unmodifiableMap(out);
        }

        /** The part this timer keeps for {@code register}. */
        public int part(Register register) {
            Integer part = parts.get(register);
            return part == null ? IDENTITY : part;
        }

        /** The parts this timer keeps for the registers of {@code target}, in
         *  the order of the target. */
        public List<Integer> parts(Target target) {
            return registers(target).stream().map(this::part).toList();
        }

        /** The values the timer keeps after {@code operation} on it. */
        public Kept after(Operation operation) {
            return switch (operation) {
                case Start start -> new Kept(start.target().isPresent() ? start.target()
                        : target, prescaler, count, parts).after(start.change());
                case Change change -> {
                    Map<Register, Integer> now = parts;
                    if (!change.mapping().isEmpty()) {
                        Map<Register, Integer> set = new EnumMap<>(Register.class);
                        set.putAll(parts);
                        set.putAll(change.mapping());
                        now = Collections.unmodifiableMap(set);
                    }
                    yield new Kept(target,
                            change.prescaler().isPresent() ? change.prescaler() : prescaler,
                            change.count().isPresent() ? change.count() : count, now);
                }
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

    /**
     * {@code tune} with each field of an operation that a timer keeps
     * already left out (SPEC.md 1.7): a target, a prescaler, a count or a
     * part of a start or a change equal to the value the timer keeps before
     * the row, in the first pass and, at the row the tune repeats to and
     * after it, in the loop, which enters the repeat row with the values the
     * last row leaves; and the cut of a start that is the whole table of
     * its source (3.7.1). A change left with no field and no reset is left
     * out, and the row leaves that timer as it is. The prescaler and the
     * count of a change at the repeat row stay, so a running effect meets
     * the operation rule 1(d) reads. The values every timer keeps after
     * each row are those of {@code tune}: a field left out equals the value
     * kept.
     */
    public static Tune lean(Tune tune) {
        List<Row> rows = tune.table().rows();
        OptionalInt repeat = tune.table().repeat();
        int loop = repeat.isPresent() && repeat.getAsInt() < rows.size()
                ? repeat.getAsInt() : rows.size();
        List<Map<Timer, Kept>> first = kept(rows);
        Map<Timer, Kept> none = new EnumMap<>(Timer.class);
        for (Timer timer : Timer.values()) {
            none.put(timer, Kept.NONE);
        }
        Map<Timer, Kept> again = rows.isEmpty() ? none : new EnumMap<>(first.getLast());
        List<Row> out = new ArrayList<>();
        for (int n = 0; n < rows.size(); n++) {
            Row row = rows.get(n);
            Map<Timer, Kept> before = n == 0 ? none : first.get(n - 1);
            Map<Timer, Operation> operations = new EnumMap<>(Timer.class);
            for (Map.Entry<Timer, Operation> one : row.operations().entrySet()) {
                Kept once = before.getOrDefault(one.getKey(), Kept.NONE);
                Kept twice = n >= loop ? again.getOrDefault(one.getKey(), Kept.NONE) : once;
                Operation lean = lean(tune, one.getValue(), once, twice, n == loop);
                if (lean != null) {
                    operations.put(one.getKey(), lean);
                }
                if (n >= loop) {
                    again.put(one.getKey(), twice.after(one.getValue()));
                }
            }
            out.add(new Row(row.registers(), operations, row.syncs(), row.syncSteps(),
                    row.claims(), row.restores()));
        }
        return new Tune(tune.title(), tune.composer(), tune.writer(), tune.rate(),
                tune.sources(), tune.transformations(), new Table<>(out, repeat),
                tune.author(), tune.comments());
    }

    /** {@code tune} with {@code author} and {@code comments} (SPEC.md 1.3). */
    static Tune credited(Tune tune, String author, String comments) {
        return new Tune(tune.title(), tune.composer(), tune.writer(), tune.rate(),
                tune.sources(), tune.transformations(), tune.table(), author, comments);
    }

    /** {@code operation} with the fields {@code once} and {@code twice},
     *  the values of the timer before the row in each pass, both keep left
     *  out, or null for a change left with no field and no reset. */
    private static @Nullable Operation lean(Tune tune, Operation operation, Kept once,
            Kept twice, boolean atRepeat) {
        return switch (operation) {
            case Start start -> {
                Optional<Target> target = start.target().equals(once.target())
                        && start.target().equals(twice.target())
                        ? Optional.empty() : start.target();
                Change change = lean(start.change(), once, twice, false);
                Optional<Cut> cut = change.cut();
                if (cut.isPresent() && selects(tune, start.source())
                        && cut.get().equals(new Cut(0, size(tune, start.source()) - 1))) {
                    cut = Optional.empty();
                }
                yield new Start(start.source(), target, start.deferred(),
                        new Change(change.prescaler(), change.count(), change.mapping(), cut,
                                change.timerReset(), change.placeReset()));
            }
            case Change change -> {
                Change lean = lean(change, once, twice, atRepeat);
                yield lean.prescaler().isEmpty() && lean.count().isEmpty()
                        && lean.mapping().isEmpty() && lean.cut().isEmpty()
                        && !lean.timerReset() && !lean.placeReset() ? null : lean;
            }
            case Stop stop -> stop;
        };
    }

    /** {@code change} with its prescaler, its count and each part that both
     *  {@code once} and {@code twice} keep left out; at the repeat row its
     *  prescaler and its count stay. */
    private static Change lean(Change change, Kept once, Kept twice, boolean atRepeat) {
        Optional<Prescaler> prescaler = !atRepeat && change.prescaler().equals(once.prescaler())
                && change.prescaler().equals(twice.prescaler())
                ? Optional.empty() : change.prescaler();
        OptionalInt count = !atRepeat && change.count().equals(once.count())
                && change.count().equals(twice.count()) ? OptionalInt.empty() : change.count();
        Map<Register, Integer> mapping = new EnumMap<>(Register.class);
        for (Map.Entry<Register, Integer> part : change.mapping().entrySet()) {
            if (once.part(part.getKey()) != part.getValue()
                    || twice.part(part.getKey()) != part.getValue()) {
                mapping.put(part.getKey(), part.getValue());
            }
        }
        return new Change(prescaler, count, Collections.unmodifiableMap(mapping), change.cut(),
                change.timerReset(), change.placeReset());
    }

    // ---------------------------------------------------------- a mapping

    /** Whether every part of {@code parts} is the identity, a list of none
     *  included. */
    public static boolean isIdentity(List<Integer> parts) {
        return parts.stream().allMatch(part -> part == IDENTITY);
    }

    /** The entry of {@code transformation} at key {@code value}.
     *
     * @throws IndexOutOfBoundsException if the transformation lacks that
     *     key
     */
    public static int written(Transformation transformation, int value) {
        return transformation.entries().get(value);
    }

    /** The start of source {@code source} of the tune on {@code target},
     *  through {@code mapping} under {@code cut}, setting every field. */
    public static Start starting(int source, Target target, Prescaler prescaler, int count,
            boolean timerReset, boolean placeReset, boolean deferred,
            Map<Register, Integer> mapping, Cut cut) {
        return new Start(source, Optional.of(target), deferred, new Change(
                Optional.of(prescaler), OptionalInt.of(count), mapping, Optional.of(cut),
                timerReset, placeReset));
    }

    /** A change of the prescaler and the count with its two resets, as a
     *  retune of a file of version 12 reads. */
    public static Change retune(Prescaler prescaler, int count, boolean timerReset,
            boolean placeReset) {
        return new Change(Optional.of(prescaler), OptionalInt.of(count), Map.of(),
                Optional.empty(), timerReset, placeReset);
    }

    /** A change of the parts of {@code mapping}, both resets clear. */
    public static Change remap(Map<Register, Integer> mapping) {
        return new Change(Optional.empty(), OptionalInt.empty(), mapping, Optional.empty(),
                false, false);
    }

    /** A change of the cut, both resets clear, as a recut of a file of
     *  version 12 reads. */
    public static Change recut(Cut cut) {
        return new Change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.of(cut), false, false);
    }

    /** A bend: the count changes and both resets stay clear. */
    public static Change bend(Prescaler prescaler, int count) {
        return retune(prescaler, count, false, false);
    }
}
