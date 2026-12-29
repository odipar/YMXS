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
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.PitchBuzzer;
import org.ymxs.YMXS.PitchTone;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Scale;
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
 * Functions that read values from a tune, and that build one. None of them
 * changes its argument.
 *
 * <p>They match on every case of a sealed interface, so a new case in
 * {@link YMXS} does not compile until it is read here.
 */
public final class Tunes {

    /** The stop. Every stop is the same. */
    public static final Stop STOP = new Stop();

    /** The number of the identity: the transformation that writes each value
     *  as it is (SPEC.md 3.6.2). */
    public static final int IDENTITY = 0;

    /** The source number of copy from frame, whose values are those of the
     *  frame (SPEC.md 3.8). */
    public static final int FRAME = 0;

    /** A row that leaves every register and effect as it is. */
    public static final Row EMPTY = new Row(Map.of(), Map.of(), Set.of(), Map.of(), Set.of(), Set.of());

    private Tunes() {
    }

    // ------------------------------------------------------------ a table

    /** The number of rows. */
    public static int size(Table<?> table) {
        return table.rows().size();
    }

    /** A table that repeats to row {@code repeat}. */
    public static <T> Table<T> repeating(List<T> rows, int repeat) {
        return new Table<>(rows, OptionalInt.of(repeat));
    }

    /** A table that plays once. */
    public static <T> Table<T> once(List<T> rows) {
        return new Table<>(rows, OptionalInt.empty());
    }

    /** A row that only sets registers. */
    public static Row row(Map<Register, Integer> registers) {
        return new Row(registers, Map.of(), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /**
     * The operations of a row, in the order of the timers.
     *
     * <p>A row can be built on any map, and some have no fixed order. A
     * writer reads the row through this function, so that it writes the same
     * file every time.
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

    /** The registers a row sets, in register order. */
    public static Map<Register, Integer> registers(Row row) {
        return ordered(row.registers());
    }

    /** The entries of a map from registers, in register order. The map is
     *  that of a row or of a mapping. */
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

    /** The longest sync (SPEC.md 1.6, 1.11). */
    public static final int MOST_STEPS = 16;

    /** The sync length of a voice before a row sets it (SPEC.md 1.6). */
    public static final int FIRST_STEPS = 1;

    /** The sync length of {@code voice} after {@code row}: the length the row
     *  sets, or otherwise {@code before}, the length before the row (SPEC.md
     *  1.6). */
    public static int steps(Row row, Voice voice, int before) {
        Integer steps = row.syncSteps().get(voice);
        return steps == null ? before : steps;
    }

    // ------------------------------------------------------------- a tune

    /** The rows, one a frame. */
    public static List<Row> rows(Tune tune) {
        return tune.table().rows();
    }

    /** The source with this number, from 1 on, or null for 0, copy from frame
     *  (SPEC.md 1.9).
     *
     *  @throws IllegalArgumentException where the tune has no source of this
     *      number */
    public static @Nullable Source source(Tune tune, int number) {
        if (!selects(tune, number)) {
            throw new IllegalArgumentException("no source " + number + ": the tune has "
                    + tune.sources().size());
        }
        return number == FRAME ? null : tune.sources().get(number - 1);
    }

    /** Whether a start can select {@code number}: 0 for copy from frame, or
     *  the number of a source of the tune (SPEC.md 1.9). */
    public static boolean selects(Tune tune, int number) {
        return number >= 0 && number <= tune.sources().size();
    }

    /** The number of rows of source {@code number}. Copy from frame has 1
     *  (SPEC.md 3.8.2). */
    public static int size(Tune tune, int number) {
        Source source = source(tune, number);
        return source == null ? 1 : size(source);
    }

    /** Whether source {@code number} repeats. Copy from frame does (SPEC.md
     *  3.8.2). */
    public static boolean repeats(Tune tune, int number) {
        Source source = source(tune, number);
        return source == null || source.table().repeat().isPresent();
    }

    /** The timers of the tune (SPEC.md 1.10): every timer that a row starts a
     *  source on, claims or restores. A program can call the player from the
     *  200 Hz clock of the operating system only where the tune leaves Timer
     *  C alone. */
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

    /** The timers that a row claims or restores (SPEC.md 1.10). The host has
     *  these before the first frame, and the rows move them between the host
     *  and the tune (4.7). The player claims the other timers of a tune
     *  before the first row. */
    public static Set<Timer> explicit(Tune tune) {
        Set<Timer> explicit = EnumSet.noneOf(Timer.class);
        for (Row row : rows(tune)) {
            explicit.addAll(row.claims());
            explicit.addAll(row.restores());
        }
        return explicit;
    }

    /** The timers that {@code row} claims, in order. */
    public static Set<Timer> claims(Row row) {
        return ordered(row.claims());
    }

    /** The timers that {@code row} restores, in order. */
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

    /** The tune with this number, from 1 on.
     *
     *  @throws IllegalArgumentException where the multi has no such tune */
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
     * The registers of a target, in the order in which its values are
     * written.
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
            case PitchTone tone -> List.of(Chip.fine(tone.voice()), Chip.coarse(tone.voice()));
            case PitchBuzzer ignored -> List.of(Register.R11, Register.R12, Register.R13);
        };
    }

    /** The highest target number of this version. The numbers up to 127 are
     *  free for later versions (SPEC.md 3.1.2). */
    public static final int LAST_TARGET = 34;

    /** The target with this number.
     *
     *  @throws IllegalArgumentException where this version has no such target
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
            case 31, 32, 33 -> new PitchTone(voice(number - 31));
            case 34 -> new PitchBuzzer();
            default -> throw new IllegalArgumentException("no target " + number
                    + ": a tune reaches 0 to " + LAST_TARGET);
        };
    }

    private static Voice voice(int at) {
        return Voice.values()[at];
    }

    /** The number of a target, 0 to {@link #LAST_TARGET}. */
    public static int number(Target target) {
        return switch (target) {
            case SetRegister set -> Chip.number(set.register());
            case SetTone tone -> (tone.sync() ? 25 : 14) + tone.voice().ordinal();
            case SetVoice voice -> (voice.sync() ? 28 : 17) + voice.voice().ordinal();
            case SetEnvelope ignored -> 20;
            case SetBuzzer ignored -> 21;
            case SetNoise noise -> 22 + noise.voice().ordinal();
            case PitchTone tone -> 31 + tone.voice().ordinal();
            case PitchBuzzer ignored -> 34;
        };
    }

    /** The name of a target, as in {@code setR0}, {@code setToneA},
     *  {@code pitchToneA} or, for a target with {@code sync} set,
     *  {@code syncToneA}. */
    public static String name(Target target) {
        return switch (target) {
            case SetRegister set -> "set" + set.register();
            case SetTone tone -> (tone.sync() ? "syncTone" : "setTone") + tone.voice();
            case SetVoice voice -> (voice.sync() ? "syncVoice" : "setVoice") + voice.voice();
            case SetEnvelope ignored -> "setEnvelope";
            case SetBuzzer ignored -> "setBuzzer";
            case SetNoise noise -> "setNoise" + noise.voice();
            case PitchTone tone -> "pitchTone" + tone.voice();
            case PitchBuzzer ignored -> "pitchBuzzer";
        };
    }

    /** The number of values in a source row for this target: one for each
     *  register, or for a pitch target the level and, with
     *  {@link PitchBuzzer}, the shape (SPEC.md 1.8). */
    public static int columns(Target target) {
        return switch (target) {
            case PitchTone ignored -> 1;
            case PitchBuzzer ignored -> 2;
            default -> registers(target).size();
        };
    }

    /**
     * The largest value of each column of a source for this target, in order.
     * For a pitch target that is the highest level and the highest shape. For
     * any other it is the largest value of the register, and a source can have
     * larger values where a transformation maps them.
     */
    public static List<Integer> mosts(Target target) {
        return switch (target) {
            case PitchTone ignored -> List.of(MOST_LEVELS - 1);
            case PitchBuzzer ignored -> List.of(MOST_LEVELS - 1, Chip.most(Register.R13));
            default -> registers(target).stream().map(Chip::most).toList();
        };
    }

    // ------------------------------------------------------ a pitch target

    /** The highest note, which is the last entry of a scale (SPEC.md
     *  3.10). */
    public static final int LAST_NOTE = 16_383;

    /** The most entries of a detune, one for each level (SPEC.md 3.10). */
    public static final int MOST_LEVELS = 16;

    /** Whether a tick on this target reads its period in a scale (SPEC.md
     *  3.10). */
    public static boolean isPitch(Target target) {
        return target instanceof PitchTone || target instanceof PitchBuzzer;
    }

    /** The scale of the tune for a pitch target, or empty where the tune does
     *  not have it. It is empty for every other target. */
    public static Optional<Scale> scale(Tune tune, Target target) {
        return switch (target) {
            case PitchTone ignored -> tune.toneScale();
            case PitchBuzzer ignored -> tune.buzzerScale();
            default -> Optional.empty();
        };
    }

    /** Whether the tune has a scale, a detune, a start on a pitch target, or
     *  a note, a detune, a level part or a shape part that a row sets. A file
     *  of such a tune has version 16, or version 17 with one of the two parts
     *  (json.md 2.1, csv.md 3.1). */
    public static boolean pitches(Tune tune) {
        return tune.toneScale().isPresent() || tune.buzzerScale().isPresent()
                || !tune.detunes().isEmpty()
                || everyOperation(tune).anyMatch(Tunes::pitches);
    }

    private static boolean pitches(Operation operation) {
        return switch (operation) {
            case Start start -> start.target().isPresent() && isPitch(start.target().get())
                    || pitches(start.change());
            case Change change -> change.note().isPresent() || change.detune().isPresent()
                    || mapsPitches(change);
            case Stop ignored -> false;
        };
    }

    /** Whether a row of the tune sets the level part or the shape part of a
     *  mapping, also to 0. A file of such a tune has version 17 (json.md 2.1,
     *  csv.md 3.1). */
    public static boolean mapsPitches(Tune tune) {
        return everyOperation(tune).anyMatch(Tunes::mapsPitches);
    }

    private static boolean mapsPitches(Operation operation) {
        return switch (operation) {
            case Start start -> mapsPitches(start.change());
            case Change change -> change.levelPart().isPresent()
                    || change.shapePart().isPresent();
            case Stop ignored -> false;
        };
    }

    private static Stream<Operation> everyOperation(Tune tune) {
        return rows(tune).stream().flatMap(row -> row.operations().values().stream());
    }

    /** The level of {@code row} of a pitch source through the level part that
     *  the timer keeps. A tick reads the entry of the detune for it (SPEC.md
     *  3.10.4).
     *
     *  @throws IndexOutOfBoundsException where the tune has no such
     *      transformation, or one that is too short for the level */
    public static int level(Tune tune, Kept kept, List<Integer> row) {
        return through(tune, kept.levelPart(), row.get(0));
    }

    /** The shape of {@code row} of a source on {@link PitchBuzzer} through the
     *  shape part that the timer keeps. A tick writes it to R13 (SPEC.md
     *  3.10.4).
     *
     *  @throws IndexOutOfBoundsException where the tune has no such
     *      transformation, or one that is too short for the shape */
    public static int shape(Tune tune, Kept kept, List<Integer> row) {
        return through(tune, kept.shapePart(), row.get(1));
    }

    private static int through(Tune tune, OptionalInt part, int value) {
        int number = part.orElse(IDENTITY);
        return number == IDENTITY ? value
                : written(tune.transformations().get(number - 1), value);
    }

    /**
     * The periods of entries 0 to {@code entries} - 1 of a scale, with the
     * calculation of SPEC.md 3.10.2. Every program that follows it has the
     * same whole numbers.
     */
    public static int[] periods(Scale scale, int entries) {
        int[] out = new int[entries];
        int octave = scale.octave();
        int line = octave / 128;                // the entries of one straight line
        long point = scale.period();            // where that line begins
        for (int from = 0; from < Math.min(octave, entries); from += line) {
            long step = ((point >> 16) * RATIO + ((point & 0xFFFF) * RATIO >> 16)) / octave;
            for (int at = from; at < Math.min(from + line, entries); at++) {
                long value = point - (at - from) * step;
                for (int entry = at; entry < entries; entry += octave) {
                    out[entry] = (int) (value + 0x8000 >> 16);
                    value >>= 1;
                }
            }
            point -= line * step;
        }
        return out;
    }

    /** 2 to the power 23, times 1 - 2^(-1/128), rounded: the part of a period
     *  between two of the 128 points of an octave. */
    private static final int RATIO = 45_303;

    // ----------------------------------------------------------- a source

    /** The number of values in a row of the source. A source without rows
     *  counts as 1, since a file then has one empty column for it. */
    public static int columns(Source source) {
        List<List<Integer>> rows = source.table().rows();
        return rows.isEmpty() ? 1 : rows.get(0).size();
    }

    /** The number of rows of the source. */
    public static int size(Source source) {
        return size(source.table());
    }

    /** The cut with every row of the source (SPEC.md 3.7.1). Files up to
     *  version 7 have no cuts, and each of their starts reads as this one. */
    public static Cut whole(Source source) {
        return new Cut(0, size(source) - 1);
    }

    /** The number of rows of a cut. It is the length of a source that plays
     *  once (SPEC.md 6.4). */
    public static int size(Cut cut) {
        return cut.last() - cut.first() + 1;
    }

    /** Rows with one value each. */
    private static List<List<Integer>> single(List<Integer> values) {
        return values.stream().map(List::of).toList();
    }

    /** A source with one value a row that repeats to row {@code repeat}. */
    public static Source repeating(String name, List<Integer> values, int repeat) {
        return new Source(name, repeating(single(values), repeat));
    }

    /** A source with one value a row that plays once. */
    public static Source once(String name, List<Integer> values) {
        return new Source(name, once(single(values)));
    }

    // ----------------------------------------------------------- an effect

    /** The cut of a start or a change, or null where it has none. A start
     *  without a cut plays the whole source, and a change without one leaves
     *  the cut as it is. */
    public static @Nullable Cut cut(Operation effect) {
        return switch (effect) {
            case Start start -> start.change().cut().orElse(null);
            case Change change -> change.cut().orElse(null);
            case Stop ignored -> null;
        };
    }

    /** The cut a start plays: the one it has, or every row of its source
     *  where it has none. For copy from frame that is row 0 (SPEC.md 1.7,
     *  3.7.1).
     *
     *  @throws IllegalArgumentException where the start has no cut and the
     *      tune has no source of its number */
    public static Cut cut(Tune tune, Start start) {
        return start.change().cut().orElseGet(() -> new Cut(0,
                size(tune, start.source()) - 1));
    }

    /** The mapping of a start or a change, in register order. For a stop it
     *  is empty. */
    public static Map<Register, Integer> mapping(Operation effect) {
        return switch (effect) {
            case Start start -> ordered(start.change().mapping());
            case Change change -> ordered(change.mapping());
            case Stop ignored -> Map.of();
        };
    }

    /**
     * The values that a timer keeps between operations: a target, a
     * prescaler, a count, the part for each register, a note, a detune, the
     * level part and the shape part (SPEC.md 1.7). A start or a change sets
     * the ones it has in its frame, also where the start is deferred or the
     * timer is idle. A stop and the repeat of the tune leave them as they are.
     *
     * <p>An empty level part or shape part is the identity.
     */
    public record Kept(Optional<Target> target, Optional<Prescaler> prescaler,
                       OptionalInt count, Map<Register, Integer> parts,
                       OptionalInt note, OptionalInt detune,
                       OptionalInt levelPart, OptionalInt shapePart) {

        /** The values of a timer before the first frame: the identity for
         *  every part, and the rest empty. */
        public static final Kept NONE = new Kept(Optional.empty(), Optional.empty(),
                OptionalInt.empty(), identity(), OptionalInt.empty(), OptionalInt.empty());

        /** Values with the identity for the level part and the shape part. */
        public Kept(Optional<Target> target, Optional<Prescaler> prescaler,
                    OptionalInt count, Map<Register, Integer> parts,
                    OptionalInt note, OptionalInt detune) {
            this(target, prescaler, count, parts, note, detune, OptionalInt.of(IDENTITY),
                    OptionalInt.of(IDENTITY));
        }

        private static Map<Register, Integer> identity() {
            Map<Register, Integer> out = new EnumMap<>(Register.class);
            for (Register register : Register.values()) {
                out.put(register, IDENTITY);
            }
            return Collections.unmodifiableMap(out);
        }

        /** The number of the transformation for {@code register}. */
        public int part(Register register) {
            Integer part = parts.get(register);
            return part == null ? IDENTITY : part;
        }

        /** The numbers of the transformations for the registers of
         *  {@code target}, in order. */
        public List<Integer> parts(Target target) {
            return registers(target).stream().map(this::part).toList();
        }

        /** The values after {@code operation}. */
        public Kept after(Operation operation) {
            return switch (operation) {
                case Start start -> new Kept(start.target().isPresent() ? start.target()
                        : target, prescaler, count, parts, note, detune, levelPart,
                        shapePart).after(start.change());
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
                            change.count().isPresent() ? change.count() : count, now,
                            change.note().isPresent() ? change.note() : note,
                            change.detune().isPresent() ? change.detune() : detune,
                            change.levelPart().isPresent() ? change.levelPart() : levelPart,
                            change.shapePart().isPresent() ? change.shapePart() : shapePart);
                }
                case Stop ignored -> this;
            };
        }
    }

    /** The values of every timer after each row, on the first pass through
     *  the rows (SPEC.md 1.7). */
    public static List<Map<Timer, Kept>> kept(List<Row> rows) {
        Map<Timer, Kept> none = new EnumMap<>(Timer.class);
        for (Timer timer : Timer.values()) {
            none.put(timer, Kept.NONE);
        }
        return kept(none, rows);
    }

    /** The values of every timer after each row, where the timers have those
     *  of {@code before} when the first of these rows is read, such as the
     *  repeat row after the last row. */
    static List<Map<Timer, Kept>> kept(Map<Timer, Kept> before, List<Row> rows) {
        List<Map<Timer, Kept>> out = new ArrayList<>();
        Map<Timer, Kept> now = new EnumMap<>(before);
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
     * The same tune with fewer fields. An operation leaves out a target,
     * prescaler, count, part, note or detune that its timer keeps already,
     * and a start leaves out a cut of the whole source (SPEC.md 1.7, 3.7.1).
     * A change with no field and no reset left is dropped.
     *
     * <p>From the repeat row on, the value must be the same both on the first
     * pass and in the loop, where the timer has the values of the last row. A
     * change on the repeat row always has its prescaler and count, since rule
     * 1(d) reads them there.
     *
     * <p>From a deferred start up to the next start that is not deferred, or
     * the next stop, a change stays as it is, because the running effect can
     * have other values than the timer keeps (SPEC.md 3.5.5).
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
        // the timers with a deferred start before the row, on the first pass
        // and in the loop
        Set<Timer> waits = EnumSet.noneOf(Timer.class);
        Set<Timer> waitsAgain = EnumSet.noneOf(Timer.class);
        for (Row row : rows) {
            row.operations().forEach((timer, one) -> wait(waitsAgain, timer, one));
        }
        List<Row> out = new ArrayList<>();
        for (int n = 0; n < rows.size(); n++) {
            Row row = rows.get(n);
            Map<Timer, Kept> before = n == 0 ? none : first.get(n - 1);
            Map<Timer, Operation> operations = new EnumMap<>(Timer.class);
            for (Map.Entry<Timer, Operation> one : row.operations().entrySet()) {
                Kept once = before.getOrDefault(one.getKey(), Kept.NONE);
                Kept twice = n >= loop ? again.getOrDefault(one.getKey(), Kept.NONE) : once;
                boolean other = waits.contains(one.getKey())
                        || n >= loop && waitsAgain.contains(one.getKey());
                Operation lean = other && one.getValue() instanceof Change ? one.getValue()
                        : lean(tune, one.getValue(), once, twice, n == loop);
                if (lean != null) {
                    operations.put(one.getKey(), lean);
                }
                wait(waits, one.getKey(), one.getValue());
                if (n >= loop) {
                    again.put(one.getKey(), twice.after(one.getValue()));
                    wait(waitsAgain, one.getKey(), one.getValue());
                }
            }
            out.add(new Row(row.registers(), operations, row.syncs(), row.syncSteps(),
                    row.claims(), row.restores()));
        }
        return with(tune, out);
    }

    /** Adds {@code timer} to {@code waits} at a deferred start, and removes it
     *  at another start or a stop. */
    private static void wait(Set<Timer> waits, Timer timer, Operation operation) {
        if (operation instanceof Start start && start.deferred()) {
            waits.add(timer);
        } else if (!(operation instanceof Change)) {
            waits.remove(timer);
        }
    }

    /** The tune with other rows, and the same repeat row. */
    static Tune with(Tune tune, List<Row> rows) {
        return new Tune(tune.title(), tune.composer(), tune.writer(), tune.rate(),
                tune.sources(), tune.transformations(),
                new Table<>(rows, tune.table().repeat()), tune.author(), tune.comments(),
                tune.toneScale(), tune.buzzerScale(), tune.detunes());
    }

    /** The tune with another author and other comments (SPEC.md 1.3). */
    static Tune credited(Tune tune, String author, String comments) {
        return new Tune(tune.title(), tune.composer(), tune.writer(), tune.rate(),
                tune.sources(), tune.transformations(), tune.table(), author, comments,
                tune.toneScale(), tune.buzzerScale(), tune.detunes());
    }

    /** {@code operation} without the fields that the timer keeps in both
     *  passes. {@code once} has the values before the row on the first pass,
     *  and {@code twice} in the loop. The result is null for a change without
     *  any field or reset left. */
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
                                change.note(), change.detune(), change.levelPart(),
                                change.shapePart(), change.timerReset(),
                                change.placeReset()));
            }
            case Change change -> {
                Change lean = lean(change, once, twice, atRepeat);
                yield lean.prescaler().isEmpty() && lean.count().isEmpty()
                        && lean.mapping().isEmpty() && lean.cut().isEmpty()
                        && lean.note().isEmpty() && lean.detune().isEmpty()
                        && !mapsPitches(lean)
                        && !lean.timerReset() && !lean.placeReset() ? null : lean;
            }
            case Stop stop -> stop;
        };
    }

    /** {@code change} without the fields that the timer keeps in both passes.
     *  On the repeat row the prescaler and count stay. */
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
                other(change.note(), once.note(), twice.note()),
                other(change.detune(), once.detune(), twice.detune()),
                other(change.levelPart(), once.levelPart(), twice.levelPart()),
                other(change.shapePart(), once.shapePart(), twice.shapePart()),
                change.timerReset(), change.placeReset());
    }

    /** {@code value}, or empty where the timer keeps it in both passes. */
    private static OptionalInt other(OptionalInt value, OptionalInt once, OptionalInt twice) {
        return value.equals(once) && value.equals(twice) ? OptionalInt.empty() : value;
    }

    // ---------------------------------------------------------- a mapping

    /** Whether every part is the identity. An empty list is too. */
    public static boolean isIdentity(List<Integer> parts) {
        return parts.stream().allMatch(part -> part == IDENTITY);
    }

    /** The value that {@code transformation} writes for {@code value}.
     *
     *  @throws IndexOutOfBoundsException where the transformation is too
     *      short for it */
    public static int written(Transformation transformation, int value) {
        return transformation.entries().get(value);
    }

    /** A start with every field set. */
    public static Start starting(int source, Target target, Prescaler prescaler, int count,
            boolean timerReset, boolean placeReset, boolean deferred,
            Map<Register, Integer> mapping, Cut cut) {
        return new Start(source, Optional.of(target), deferred, new Change(
                Optional.of(prescaler), OptionalInt.of(count), mapping, Optional.of(cut),
                timerReset, placeReset));
    }

    /** A change of the rate: the {@code retune} of files up to version 12. */
    public static Change retune(Prescaler prescaler, int count, boolean timerReset,
            boolean placeReset) {
        return new Change(Optional.of(prescaler), OptionalInt.of(count), Map.of(),
                Optional.empty(), timerReset, placeReset);
    }

    /** A change of the mapping: the {@code remap} of files up to version 12. */
    public static Change remap(Map<Register, Integer> mapping) {
        return new Change(Optional.empty(), OptionalInt.empty(), mapping, Optional.empty(),
                false, false);
    }

    /** A change of the cut: the {@code recut} of files up to version 12. */
    public static Change recut(Cut cut) {
        return new Change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.of(cut), false, false);
    }

    /** A change of the count, without a reset, to bend a note. */
    public static Change bend(Prescaler prescaler, int count) {
        return retune(prescaler, count, false, false);
    }
}
