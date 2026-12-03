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
 * A tune of a file of version 3 to 12, whose starts and remaps select a
 * source and transformations by their number in the file, built into the
 * structure (json.md 2.4). Both readers read a timer of such a file into
 * {@link Shape}s, and this builds the lists of the tune and the operations
 * that select by number from them.
 *
 * <p>The lists are those SPEC.md 1.9 of version 12 defined: the sources
 * in first-start order, copy from frame excluded, two equal sources one,
 * and the transformations in first-use order, rows, then timers A to D,
 * then parts from part 0 within each start and remap, two equal
 * transformations one. A start sets its target and the part of every
 * register of its target, part i of its mapping for register i, the
 * identity where the mapping has no parts. A remap sets, for each target a
 * start on its timer runs on, part i for register i of that target.
 *
 * <p>A row of such a file has a sync length of each voice, 1 where the row
 * leaves the voice out, and this builds the lengths the rows set, so that
 * every frame has the length of its row (json.md 5.5).
 */
final class Version12 {

    private Version12() {
    }

    /** One row's operation on one timer as a file of version 3 to 12 has
     *  it, before the lists of the tune are built. */
    sealed interface Shape permits Other, Begin, Remap { }

    /** A retune, a stop or a recut, read as the operation it is. */
    record Other(Operation operation) implements Shape { }

    /** A start: its source as the file numbers it, 0 for copy from frame,
     *  and its mapping as the part numbers of the file, part i for value i,
     *  none for the mapping 0 and for a file of version 6 or before. */
    record Begin(int source, Target target, Prescaler prescaler, int count,
                 boolean timerReset, boolean placeReset, boolean deferred,
                 List<Integer> parts, Cut cut) implements Shape { }

    /** A remap: its mapping as the part numbers of the file, none for the
     *  mapping 0. */
    record Remap(List<Integer> parts) implements Shape { }

    /**
     * The tune of a file of version 3 to 12: {@code shapes} the operations
     * of each row as read, {@code steps} the sync lengths of each row as
     * read, a voice absent at a length of 1, {@code sources} and {@code
     * transformations} the lists of the file.
     *
     * @throws IllegalArgumentException with the line of the first mapping
     *     of another number of parts than a target of its timer reads, or
     *     with a line for each source of the file no row starts and each
     *     transformation no row maps through (json.md 8.1, csv.md 5.1)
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
                        // a remap on a timer no row starts a source on sets no
                        // part, and the row leaves that timer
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
     * The sync lengths the rows set, out of the sync length of each voice
     * at each row of a file of version 12 or before, {@code steps}, a voice
     * absent at a length of 1. A row sets the length of a voice where it
     * differs from the voice's length at the row before, row 0 where it
     * differs from 1, and the repeat row also where it differs from the
     * length at the last row, so the length a voice keeps after each row in
     * every pass is its length at the row (json.md 5.5).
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

    /** The sync length of {@code voice} at row {@code at} of a file of
     *  version 12 or before: its entry, and 1 where the row leaves the voice
     *  out. */
    private static int length(List<Map<Voice, Integer>> steps, int at, Voice voice) {
        Integer length = steps.get(at).get(voice);
        return length == null ? Tunes.FIRST_STEPS : length;
    }

    /** The part numbers of the file that a shape maps through: those of a
     *  start or a remap. */
    private static List<Integer> parts(@Nullable Shape shape) {
        return switch (shape) {
            case Begin begin -> begin.parts();
            case Remap remap -> remap.parts();
            case Other ignored -> List.of();
            case null -> List.of();
        };
    }

    /** The part of each register of {@code target}: part i of {@code parts}
     *  for register i, a transformation of the file numbered by the list
     *  of the tune, and the identity for every register where the mapping
     *  has no parts. */
    private static void put(Map<Register, Integer> mapping, Target target, List<Integer> parts,
                            List<Transformation> file, List<Transformation> used) {
        List<Register> registers = Tunes.registers(target);
        for (int at = 0; at < registers.size(); at++) {
            int part = parts.isEmpty() ? Tunes.IDENTITY : parts.get(at);
            mapping.put(registers.get(at), part == Tunes.IDENTITY ? Tunes.IDENTITY
                    : used.indexOf(file.get(part - 1)) + 1);
        }
    }

    /** The targets of the starts on each timer, in first-start order. */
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
     * Verifies that each mapping of parts has a part for each value a
     * target of its timer reads: a start's against its target, a remap's
     * against the target of each start on its timer, in first-start order.
     * Version 12 defined such a mapping as an error of the structure, and
     * the parts of this version map a register each, so a reader reports
     * it as an error of the form.
     *
     * @throws IllegalArgumentException with the line of the first, in row
     *     order and timer order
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
