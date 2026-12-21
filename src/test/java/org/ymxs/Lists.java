package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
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
 * The sources and the transformations of a tune a test builds. A start
 * selects a source, and a mapping a transformation, by the number {@link
 * #source} and {@link #transformation} return for it, one number for equal
 * values; {@link #tune} then lists those its rows select and numbers them
 * from 1 in first-use order: rows in order, timers A to D,
 * the source of a start, then the parts of a mapping in register order.
 * Copy from frame and the identity are 0 throughout.
 */
final class Lists {

    private static final List<Source> SOURCES = new ArrayList<>();
    private static final List<Transformation> TRANSFORMATIONS = new ArrayList<>();

    private Lists() {}

    /** The number a start of a test selects {@code source} by. */
    static synchronized int source(Source source) {
        int at = SOURCES.indexOf(source);
        if (at < 0) {
            SOURCES.add(source);
            at = SOURCES.size() - 1;
        }
        return at + 1;
    }

    /** The number a mapping of a test selects {@code transformation}
     *  by. */
    static synchronized int transformation(Transformation transformation) {
        int at = TRANSFORMATIONS.indexOf(transformation);
        if (at < 0) {
            TRANSFORMATIONS.add(transformation);
            at = TRANSFORMATIONS.size() - 1;
        }
        return at + 1;
    }

    /** The part of {@code register} through {@code transformation}. */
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

    /** The parts of the registers of {@code target}, part i of {@code
     *  parts} for register i, null the identity. */
    static Map<Register, Integer> on(Target target, @Nullable Transformation... parts) {
        Map<Register, Integer> out = new EnumMap<>(Register.class);
        List<Register> registers = Tunes.registers(target);
        for (int at = 0; at < registers.size(); at++) {
            Transformation part = parts[at];
            out.put(registers.get(at), part == null ? Tunes.IDENTITY : transformation(part));
        }
        return out;
    }

    /** The start of {@code source} on {@code target} at the prescaler, the
     *  count and the resets of {@code rate}, through {@code mapping}, under
     *  the whole table of the source. */
    static Start start(Target target, Source source, Change rate, boolean deferred,
                       Map<Register, Integer> mapping) {
        return new Start(source(source), Optional.of(target), deferred, new Change(
                rate.prescaler(), rate.count(), mapping, Optional.of(Tunes.whole(source)),
                rate.timerReset(), rate.placeReset()));
    }

    /** The start of {@code source} on {@code target} setting every field. */
    static Start starting(Target target, Source source, Prescaler prescaler, int count,
            boolean timerReset, boolean placeReset, boolean deferred,
            Map<Register, Integer> mapping, Cut cut) {
        return Tunes.starting(source(source), target, prescaler, count, timerReset,
                placeReset, deferred, mapping, cut);
    }

    /** The start of copy from frame on {@code target} setting every
     *  field. */
    static Start copying(Target target, Prescaler prescaler, int count, boolean timerReset,
            boolean placeReset, boolean deferred, Map<Register, Integer> mapping, Cut cut) {
        return Tunes.starting(Tunes.FRAME, target, prescaler, count, timerReset, placeReset,
                deferred, mapping, cut);
    }

    /** A tune of these rows, the three texts empty. */
    static Tune tune(int rate, Table<Row> table) {
        return tune("", "", "", rate, table);
    }

    /** A tune of these rows, its sources and its transformations those
     *  the rows select, numbered in first-use order. */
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
        return new Tune(title, composer, writer, rate, sources, transformations,
                new Table<>(rows, table.repeat()));
    }

    /** {@code tune} with these rows, whose sources and transformations are
     *  numbers of the lists of {@code tune}. {@link #tune} reads the numbers
     *  of {@link #source}, so the rows of a tune it returns come here. */
    static Tune withRows(Tune tune, List<Row> rows) {
        return new Tune(tune.title(), tune.composer(), tune.writer(), tune.rate(),
                tune.sources(), tune.transformations(),
                new Table<>(rows, tune.table().repeat()));
    }

    /** The change with its parts numbered into {@code transformations}. */
    private static Change change(Change change, List<Transformation> transformations) {
        Map<Register, Integer> mapping = new EnumMap<>(Register.class);
        for (Map.Entry<Register, Integer> one : Tunes.ordered(change.mapping()).entrySet()) {
            mapping.put(one.getKey(), one.getValue() == Tunes.IDENTITY ? Tunes.IDENTITY
                    : number(transformations, TRANSFORMATIONS.get(one.getValue() - 1)));
        }
        return new Change(change.prescaler(), change.count(), mapping, change.cut(),
                change.timerReset(), change.placeReset());
    }

    /** The number of {@code value} in {@code list}, added where absent. */
    private static <T> int number(List<T> list, T value) {
        int at = list.indexOf(value);
        if (at < 0) {
            list.add(value);
            at = list.size() - 1;
        }
        return at + 1;
    }
}
