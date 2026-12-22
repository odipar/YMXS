package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * Converts a tune of a file up to version 12 to the current structure
 * (json.md 2.4). The readers of JSON and CSV read each operation of such a
 * file as a {@link Shape}, and this class makes the operations and lists of
 * the tune from them.
 *
 * <ul>
 * <li>Lists. In the file a start and a mapping select from the lists of the
 *     file. The tune has the sources and transformations in the order in
 *     which the rows first use them, and equal ones once, as SPEC.md 1.9 of
 *     version 12 defines. Rows are read in order, in each row timers A to D,
 *     and in each mapping from part 0.
 * <li>Mapping. In the file part i of a mapping is for value i of a source
 *     row. In the tune it is for a register: the one that the target writes
 *     value i to. A remap applies to the registers of every target that is
 *     started on its timer.
 * <li>Sync lengths. In the file each row has the length of every voice, and 1
 *     where it has none. The tune sets a length only where it changes
 *     (json.md 5.5).
 * </ul>
 */
final class Version12 {

    private Version12() {
    }

    /** The operation of one row on one timer, as the file has it. */
    sealed interface Shape permits Other, Begin, Remap { }

    /** A retune, a stop or a recut. It does not depend on the lists. */
    record Other(Operation operation) implements Shape { }

    /** A start. {@code source} is the number in the file, 0 for copy from
     *  frame. {@code parts} has the number in the file of the transformation
     *  for each value, and is empty where every part is the identity. */
    record Begin(int source, Target target, Prescaler prescaler, int count,
                 boolean timerReset, boolean placeReset, boolean deferred,
                 List<Integer> parts, Cut cut) implements Shape { }

    /** A remap, with {@code parts} as in {@link Begin}. */
    record Remap(List<Integer> parts) implements Shape { }

    /**
     * Builds the tune. {@code shapes} and {@code steps} are the operations
     * and sync lengths of each row, and {@code sources} and
     * {@code transformations} the lists, all as the file has them. A voice
     * that is not in {@code steps} has length 1.
     *
     * @throws IllegalArgumentException where a mapping does not have a part
     *     for each value of its target, or where no row uses a source or
     *     transformation of the file (json.md 8.1, csv.md 5.1)
     */
    static Tune tune(String title, String composer, String writer, int rate,
                     List<Map<Register, Integer>> registers, List<Map<Timer, Shape>> shapes,
                     List<Set<Voice>> syncs, List<Map<Voice, Integer>> steps,
                     OptionalInt repeat, List<Source> sources,
                     List<Transformation> transformations) {
        fit(shapes);
        List<Source> started = new ArrayList<>();
        List<Transformation> used = new ArrayList<>();
        for (Map<Timer, Shape> row : shapes) {
            for (Timer timer : Timer.values()) {
                Shape shape = row.get(timer);
                if (shape instanceof Begin begin && begin.source() > 0
                        && !started.contains(sources.get(begin.source() - 1))) {
                    started.add(sources.get(begin.source() - 1));
                }
                for (int part : parts(shape)) {
                    if (part > 0 && !used.contains(transformations.get(part - 1))) {
                        used.add(transformations.get(part - 1));
                    }
                }
            }
        }
        List<String> wrong = new ArrayList<>();
        for (int at = 0; at < sources.size(); at++) {
            if (!started.contains(sources.get(at))) {
                wrong.add("source " + (at + 1) + ", " + Check.named(sources.get(at).name())
                        + ", is started by no row, and a source a tune does not run is"
                        + " dropped where this form is read");
            }
        }
        for (int at = 0; at < transformations.size(); at++) {
            if (!used.contains(transformations.get(at))) {
                wrong.add("transformation " + (at + 1) + ", "
                        + Check.named(transformations.get(at).name()) + ", is used by no row,"
                        + " and a transformation a tune does not map through is dropped"
                        + " where this form is read");
            }
        }
        if (!wrong.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", wrong));
        }
        Map<Timer, Set<Target>> targets = targets(shapes);
        List<Map<Voice, Integer>> lengths = lengths(steps, repeat);
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < shapes.size(); at++) {
            Map<Timer, Operation> operations = new EnumMap<>(Timer.class);
            for (Map.Entry<Timer, Shape> one : shapes.get(at).entrySet()) {
                Operation operation = switch (one.getValue()) {
                    case Other other -> other.operation();
                    case Begin begin -> {
                        Map<Register, Integer> mapping = new EnumMap<>(Register.class);
                        put(mapping, begin.target(), begin.parts(), transformations, used);
                        yield Tunes.starting(begin.source() == Tunes.FRAME ? Tunes.FRAME
                                : started.indexOf(sources.get(begin.source() - 1)) + 1,
                                begin.target(), begin.prescaler(), begin.count(),
                                begin.timerReset(), begin.placeReset(), begin.deferred(),
                                mapping, begin.cut());
                    }
                    case Remap remap -> {
                        Map<Register, Integer> mapping = new EnumMap<>(Register.class);
                        for (Target target : targets.getOrDefault(one.getKey(), Set.of())) {
                            put(mapping, target, remap.parts(), transformations, used);
                        }
                        // no row starts a source on this timer, so the remap
                        // has no registers and is dropped
                        yield mapping.isEmpty() ? null : Tunes.remap(mapping);
                    }
                };
                if (operation != null) {
                    operations.put(one.getKey(), operation);
                }
            }
            rows.add(new Row(registers.get(at), operations, syncs.get(at), lengths.get(at), Set.of(), Set.of()));
        }
        return new Tune(title, composer, writer, rate, started, used,
                new Table<>(rows, repeat));
    }

    /**
     * The sync lengths that the rows set, from the length of every voice at
     * every row (json.md 5.5). A row sets a length that differs from the row
     * before; before row 0 the length is 1. The repeat row also sets one that
     * differs from the last row, since the loop comes from there.
     */
    private static List<Map<Voice, Integer>> lengths(List<Map<Voice, Integer>> steps,
                                                     OptionalInt repeat) {
        List<Map<Voice, Integer>> out = new ArrayList<>();
        for (int at = 0; at < steps.size(); at++) {
            Map<Voice, Integer> sets = new EnumMap<>(Voice.class);
            for (Voice voice : Voice.values()) {
                int length = length(steps, at, voice);
                int before = at == 0 ? Tunes.FIRST_STEPS : length(steps, at - 1, voice);
                boolean loops = repeat.isPresent() && repeat.getAsInt() == at
                        && length != length(steps, steps.size() - 1, voice);
                if (length != before || loops) {
                    sets.put(voice, length);
                }
            }
            out.add(sets);
        }
        return out;
    }

    /** The sync length of {@code voice} at row {@code at} of the file: 1
     *  where the file has none. */
    private static int length(List<Map<Voice, Integer>> steps, int at, Voice voice) {
        Integer length = steps.get(at).get(voice);
        return length == null ? Tunes.FIRST_STEPS : length;
    }

    /** The parts of a start or a remap, as the file has them. */
    private static List<Integer> parts(@Nullable Shape shape) {
        return switch (shape) {
            case Begin begin -> begin.parts();
            case Remap remap -> remap.parts();
            case Other ignored -> List.of();
            case null -> List.of();
        };
    }

    /** Adds the part of each register of {@code target} to {@code mapping},
     *  with the numbers of the tune. Without parts every register has the
     *  identity. */
    private static void put(Map<Register, Integer> mapping, Target target, List<Integer> parts,
                            List<Transformation> file, List<Transformation> used) {
        List<Register> registers = Tunes.registers(target);
        for (int at = 0; at < registers.size(); at++) {
            int part = parts.isEmpty() ? Tunes.IDENTITY : parts.get(at);
            mapping.put(registers.get(at), part == Tunes.IDENTITY ? Tunes.IDENTITY
                    : used.indexOf(file.get(part - 1)) + 1);
        }
    }

    /** The targets that are started on each timer, in the order of their
     *  first start. */
    private static Map<Timer, Set<Target>> targets(List<Map<Timer, Shape>> shapes) {
        Map<Timer, Set<Target>> out = new EnumMap<>(Timer.class);
        for (Map<Timer, Shape> row : shapes) {
            for (Map.Entry<Timer, Shape> one : row.entrySet()) {
                if (one.getValue() instanceof Begin begin) {
                    out.computeIfAbsent(one.getKey(), timer -> new LinkedHashSet<>())
                            .add(begin.target());
                }
            }
        }
        return out;
    }

    /**
     * Checks that each mapping has a part for each value of its target. For a
     * remap this is every target that is started on its timer.
     *
     * @throws IllegalArgumentException for the first mapping where that is
     *     not so
     */
    private static void fit(List<Map<Timer, Shape>> shapes) {
        Map<Timer, Set<Target>> targets = targets(shapes);
        for (int at = 0; at < shapes.size(); at++) {
            for (Timer timer : Timer.values()) {
                Shape shape = shapes.get(at).get(timer);
                List<Target> against = switch (shape) {
                    case Begin begin -> List.of(begin.target());
                    case Remap ignored -> List.copyOf(targets.getOrDefault(timer, Set.of()));
                    case Other ignored -> List.of();
                    case null -> List.of();
                };
                List<Integer> parts = parts(shape);
                for (Target target : against) {
                    if (!parts.isEmpty() && parts.size() != Tunes.columns(target)) {
                        throw new IllegalArgumentException("row " + at + ": Timer " + timer
                                + ": a mapping of " + parts.size() + " parts on "
                                + Tunes.name(target) + ", which reads "
                                + Tunes.columns(target));
                    }
                }
            }
        }
    }
}
