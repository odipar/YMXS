package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Tune;

/**
 * The filter for rule 5 of SPEC.md 6 (doc/tools.md 3.9). It leaves out the
 * periods that the rule reports for the rows of a tune.
 *
 * <p>The first row after a silence sets a period that has changed in it. So
 * each row in which the tone or the noise is heard has the same period as
 * before, in every pass.
 */
public final class Unheard {

    /** The filtered tune, and the number of values that it leaves out. */
    public record Filtered(Tune tune, int left) { }

    /** What a row does with a period. */
    enum Place {
        /** The row keeps its value, and can set an earlier one. */
        KEEPS,
        /** Rule 5 counts the row: it leaves the period out. */
        LEAVES,
        /** An effect runs on the period, or waits to start on it. */
        USES,
        /** As {@link #USES}, and the effect is copy from frame. */
        COPIES,
        /** The last row of a tune that plays once, in a silence. */
        ENDS;

        boolean uses() {
            return this == USES || this == COPIES;
        }
    }

    private final List<Row> rows;
    private final List<Place[]> places;
    private final OptionalInt repeat;
    private int left;

    private Unheard(Tune tune) {
        rows = new ArrayList<>(tune.table().rows());
        places = Check.places(tune);
        repeat = tune.table().repeat();
    }

    /** Filters a tune. It must have no errors. */
    public static Filtered of(Tune tune) {
        Unheard out = new Unheard(tune);
        for (int period = 0; period < Check.PERIODS.size(); period++) {
            for (Register register : Check.PERIODS.get(period)) {
                out.leave(period, register);
            }
        }
        return new Filtered(Tunes.with(tune, out.rows), out.left);
    }

    /**
     * Leaves out the values of one register in the silent rows. The row after
     * the silence sets the last of them, where it does not set the register
     * itself. Where the chip still has the value from before the silence, that
     * row leaves it out too.
     *
     * <p>In three cases that row cannot set the value, and the last silent row
     * that sets the register keeps it: an effect runs on the period from
     * there, copy from frame runs there, so that the value of the row comes at
     * the first tick (SPEC.md 3.8.3), or that row is the repeat row and the
     * value is not the same in each pass.
     *
     * <p>A value is empty where it is not known: before a row sets the
     * register, and after an effect ran on it.
     */
    private void leave(int period, Register register) {
        OptionalInt before = repeat.isEmpty() ? OptionalInt.empty()
                : after(period, register, repeat.getAsInt());
        OptionalInt after = after(period, register, rows.size());
        OptionalInt chip = OptionalInt.empty();
        List<Integer> silent = new ArrayList<>(); // its rows that set the register
        for (int at = 0; at < rows.size(); at++) {
            Place place = places.get(at)[period];
            if (place == Place.LEAVES) {
                if (rows.get(at).registers().containsKey(register)) {
                    silent.add(at);
                }
                continue;
            }
            boolean repeats = repeat.equals(OptionalInt.of(at));
            silence(silent, period, register, chip, at, !repeats, after);
            silent.clear();
            if (repeats) {
                // the next pass comes here from the last row
                chip = before.equals(after) ? before : OptionalInt.empty();
            }
            Integer value = rows.get(at).registers().get(register);
            if (value != null) {
                chip = OptionalInt.of(value);
            }
            if (place.uses()) {
                chip = OptionalInt.empty();
            }
        }
        // a tune that plays once has no silence here: its last row is not in
        // one
        silence(silent, period, register, chip, repeat.orElse(0), false, before);
    }

    /**
     * Leaves out the values of the register in the rows of {@code silent}.
     * {@code to} is the row that is played after them. It can always set the
     * last value where {@code every} is set. Otherwise it can do so only for
     * the value {@code other}, which the register has there when the row is
     * reached the other way.
     */
    private void silence(List<Integer> silent, int period, Register register,
            OptionalInt chip, int to, boolean every, OptionalInt other) {
        if (silent.isEmpty()) {
            return;
        }
        int last = rows.get(silent.getLast()).registers().getOrDefault(register, 0);
        Integer value = rows.get(to).registers().get(register);
        Place place = places.get(to)[period];
        if (value != null && place != Place.COPIES) {
            if (every && place == Place.KEEPS && chip.equals(OptionalInt.of(value))) {
                silent.add(to);
            }
        } else if (!chip.equals(OptionalInt.of(last)) && place != Place.ENDS) {
            if (place == Place.KEEPS && (every || other.equals(OptionalInt.of(last)))) {
                change(to).put(register, last);
            } else {
                silent.removeLast();
            }
        }
        for (int at : silent) {
            change(at).remove(register);
            left++;
        }
    }

    /** The value of the register after the rows before {@code end}, in the
     *  first pass. */
    private OptionalInt after(int period, Register register, int end) {
        for (int at = end - 1; at >= 0 && !places.get(at)[period].uses(); at--) {
            Integer value = rows.get(at).registers().get(register);
            if (value != null) {
                return OptionalInt.of(value);
            }
        }
        return OptionalInt.empty();
    }

    /** The registers of a row for a change, as a copy. */
    private Map<Register, Integer> change(int at) {
        Row row = rows.get(at);
        Map<Register, Integer> registers = new EnumMap<>(Register.class);
        registers.putAll(row.registers());
        rows.set(at, new Row(registers, row.operations(), row.syncs(), row.syncSteps(),
                row.claims(), row.restores()));
        return registers;
    }
}
