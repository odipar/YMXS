package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.jspecify.annotations.Nullable;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Metadata;
import org.ymxs.YMXS.Operation;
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

/**
 * Makes the lists of a tune that a test builds. A test selects a source or a
 * transformation with the number that {@link #source} or
 * {@link #transformation} returns for it, which is the same for equal values.
 * {@link #tune} then makes a tune with only those that its rows select,
 * numbered from 1 in the order of first use. That order is by row, then
 * Timers A to D, then the source of a start, then the parts of a mapping in
 * the order of the registers, the level part and the shape part. Copy from
 * frame and the identity are always 0.
 */
final class Lists {

    private static final List<Source> SOURCES = new ArrayList<>();
    private static final List<Transformation> TRANSFORMATIONS = new ArrayList<>();

    private Lists() {}

    /** The number for {@code source} in a start. */
    static synchronized int source(Source source) {
        int at = SOURCES.indexOf(source);
        if (at < 0) {
            SOURCES.add(source);
            at = SOURCES.size() - 1;
        }
        return at + 1;
    }

    /** The number for {@code transformation} in a mapping. */
    static synchronized int transformation(Transformation transformation) {
        int at = TRANSFORMATIONS.indexOf(transformation);
        if (at < 0) {
            TRANSFORMATIONS.add(transformation);
            at = TRANSFORMATIONS.size() - 1;
        }
        return at + 1;
    }

    /** A mapping with {@code transformation} for {@code register}. */
    static Map<Register, Integer> through(Register register, Transformation transformation) {
        return Map.of(register, transformation(transformation));
    }

    /** The identity for every register of {@code target}. */
    static Map<Register, Integer> identity(Target target) {
        Map<Register, Integer> out = new EnumMap<>(Register.class);
        for (Register register : Tunes.registers(target)) {
            out.put(register, Tunes.IDENTITY);
        }
        return out;
    }

    /** A mapping for the registers of {@code target}, in its order. A null in
     *  {@code parts} is the identity. */
    static Map<Register, Integer> on(Target target, @Nullable Transformation... parts) {
        Map<Register, Integer> out = new EnumMap<>(Register.class);
        List<Register> registers = Tunes.registers(target);
        for (int at = 0; at < registers.size(); at++) {
            Transformation part = parts[at];
            out.put(registers.get(at), part == null ? Tunes.IDENTITY : transformation(part));
        }
        return out;
    }

    /** A start of {@code source} on {@code target}, with {@code mapping} for
     *  the registers, a cut of the whole source, and every other field of
     *  {@code rate}. */
    static Start start(Target target, Source source, Change rate, boolean deferred,
                       Map<Register, Integer> mapping) {
        return new Start(source(source), Optional.of(target), deferred, new Change(
                rate.prescaler(), rate.count(), mapping, Optional.of(Tunes.whole(source)),
                rate.note(), rate.detune(), rate.levelPart(), rate.shapePart(),
                rate.timerReset(), rate.placeReset()));
    }

    /** A start of {@code source} on {@code target} that sets every field. */
    static Start starting(Target target, Source source, Prescaler prescaler, int count,
            boolean timerReset, boolean placeReset, boolean deferred,
            Map<Register, Integer> mapping, Cut cut) {
        return Tunes.starting(source(source), target, prescaler, count, timerReset,
                placeReset, deferred, mapping, cut);
    }

    /** A start of copy from frame on {@code target} that sets every field. */
    static Start copying(Target target, Prescaler prescaler, int count, boolean timerReset,
            boolean placeReset, boolean deferred, Map<Register, Integer> mapping, Cut cut) {
        return Tunes.starting(Tunes.FRAME, target, prescaler, count, timerReset, placeReset,
                deferred, mapping, cut);
    }

    /** A tune with these rows, and empty texts. */
    static Tune tune(int rate, Table<Row> table) {
        return tune("", "", "", rate, table);
    }

    /** A tune with these rows. Its sources and transformations are those that
     *  the rows select, numbered in the order of first use. */
    static synchronized Tune tune(String title, String composer, String writer, int rate,
                                  Table<Row> table) {
        List<Source> sources = new ArrayList<>();
        List<Transformation> transformations = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        for (Row row : table.rows()) {
            Map<Timer, Operation> operations = new EnumMap<>(Timer.class);
            for (Map.Entry<Timer, Operation> one : Tunes.operations(row).entrySet()) {
                operations.put(one.getKey(), switch (one.getValue()) {
                    case Start start -> new Start(start.source() == Tunes.FRAME ? Tunes.FRAME
                            : number(sources, SOURCES.get(start.source() - 1)), start.target(),
                            start.deferred(), change(start.change(), transformations));
                    case Change change -> change(change, transformations);
                    case Stop stop -> stop;
                });
            }
            rows.add(new Row(row.registers(), operations, row.syncs(), row.syncSteps(),
                    row.claims(), row.restores()));
        }
        return new Tune(new Metadata(title, composer, writer), rate, sources, transformations,
                new Table<>(rows, table.repeat()));
    }

    /** {@code tune} with these rows, whose numbers are already those of its
     *  lists. {@link #tune} would read them as those of {@link #source}. */
    static Tune withRows(Tune tune, List<Row> rows) {
        return Tunes.with(tune, rows);
    }

    /** The change with the numbers of its mapping in {@code transformations}. */
    private static Change change(Change change, List<Transformation> transformations) {
        Map<Register, Integer> mapping = new EnumMap<>(Register.class);
        for (Map.Entry<Register, Integer> one : Tunes.ordered(change.mapping()).entrySet()) {
            mapping.put(one.getKey(), part(one.getValue(), transformations));
        }
        OptionalInt levelPart = part(change.levelPart(), transformations);
        return new Change(change.prescaler(), change.count(), mapping, change.cut(),
                change.note(), change.detune(), levelPart,
                part(change.shapePart(), transformations), change.timerReset(),
                change.placeReset());
    }

    private static OptionalInt part(OptionalInt part, List<Transformation> transformations) {
        return part.isEmpty() ? part
                : OptionalInt.of(part(part.getAsInt(), transformations));
    }

    /** The number in {@code transformations} for a part of a mapping. */
    private static int part(int part, List<Transformation> transformations) {
        return part == Tunes.IDENTITY ? part
                : number(transformations, TRANSFORMATIONS.get(part - 1));
    }

    /** The number of {@code value} in {@code list}. A value that is not in
     *  the list yet is added at the end. */
    private static <T> int number(List<T> list, T value) {
        int at = list.indexOf(value);
        if (at < 0) {
            list.add(value);
            at = list.size() - 1;
        }
        return at + 1;
    }
}
