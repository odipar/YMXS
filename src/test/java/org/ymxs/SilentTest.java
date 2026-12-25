package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Voice;

/**
 * Tests rule 5 of SPEC.md 6: a row leaves the period of a silent tone alone.
 * The cases are those of {@code go/check/silent_test.go}.
 *
 * <p>In most cases R7 is 56, which has the three tones on and the noise off.
 */
final class SilentTest {

    static final Source SQUARE = Tunes.repeating("square", List.of(15, 0), 0);
    static final Source DRUM = Tunes.once("drum", List.of(8, 12, 15, 13));
    static final Source LOW = Tunes.repeating("low", List.of(1, 2), 0);

    private static final String TONE_A = " the tone period of voice A while it has volume 0 or"
            + " its tone off";
    private static final String NOISE = " the noise period while each voice has volume 0 or its"
            + " noise off";
    private static final String RECKONED = ", which rests on how long a source that plays once"
            + " runs, reckoned from its rate";

    /** The warnings of a tune with these rows that repeats to row 0. */
    private static List<String> writing(Row... rows) {
        return writing(Tunes.repeating(List.of(rows), 0));
    }

    /** The warnings of a tune without errors. */
    private static List<String> writing(Table<Row> table) {
        YMXS.Tune tune = Lists.tune(50, table);
        assertEquals(List.of(), Check.of(tune));
        return Check.writing(tune);
    }

    /** A row that sets registers. The arguments are pairs of a number and a
     *  value. */
    static Row sets(int... pairs) {
        Map<Register, Integer> out = new java.util.EnumMap<>(Register.class);
        for (int at = 0; at < pairs.length; at += 2) {
            out.put(Chip.register(pairs[at]), pairs[at + 1]);
        }
        return Tunes.row(out);
    }

    /** This row with an operation on a timer. */
    static Row with(Row row, Timer timer, Operation operation) {
        return new Row(row.registers(), Map.of(timer, operation), Set.of(), Map.of(), Set.of(),
                Set.of());
    }

    /** A start of the source on one register. At 200 and 200 a timer has one
     *  or two ticks a frame, and at 4 and 100 more than a hundred. */
    static Operation start(int register, Source source, Prescaler prescaler, int count,
            boolean deferred) {
        return Lists.start(Tunes.setting(Chip.register(register)), source,
                Tunes.retune(prescaler, count, true, true), deferred, Map.of());
    }

    static Operation start(int register, Source source) {
        return start(register, source, Prescaler.BY_4, 100, false);
    }

    @Test
    void aSilentToneIsOneLineForAllItsRows() {
        assertEquals(List.of("rows 1 to 3: 2 of them set" + TONE_A),
                writing(sets(7, 56, 8, 0), sets(0, 100), sets(), sets(1, 2),
                        sets(8, 12, 0, 90), sets(0, 91)), "R8 is 0 until row 4");
        assertEquals(List.of("row 1: this row sets the tone period of voice C while it has"
                + " volume 0 or its tone off"),
                writing(sets(10, 12), sets(7, 60, 5, 1), sets(7, 56, 4, 1)),
                "R7 has the tone of voice C off, from the row that sets both");
        assertEquals(List.of(), writing(sets(7, 56, 8, 16), sets(0, 100)),
                "the level of the envelope");
    }

    /** The noise is silent only where it is so for all three voices. */
    @Test
    void theNoiseIsSilentWhereNoVoiceHasIt() {
        assertEquals(List.of("row 2: this row sets" + NOISE,
                        "rows 3 to 4: Timer B runs on R6 in 2 of them while each voice has volume"
                                + " 0 or its noise off"),
                writing(sets(7, 0b110111, 8, 12), sets(6, 4), sets(8, 0, 6, 5),
                        with(sets(), Timer.B, start(6, LOW)), sets(),
                        with(sets(8, 9), Timer.B, Tunes.STOP)),
                "voice A alone has noise, and its volume is 0 in rows 2 to 4");
        assertEquals(List.of(), writing(sets(7, 0b000111, 8, 0, 9, 0, 10, 1), sets(6, 4)),
                "voice C has noise");
    }

    /** A register that no row has set yet counts as heard, from row 0 and
     *  again from the repeat row (rule 5(c)). */
    @Test
    void anUnknownValueCountsAsHeard() {
        assertEquals(List.of(), writing(sets(), sets(0, 100, 6, 3)));
        assertEquals(List.of("row 1: this row sets" + TONE_A, "row 1: this row sets" + NOISE),
                writing(sets(7, 63), sets(0, 100, 6, 3)), "R7 alone");
        assertEquals(List.of("row 4: this row sets" + TONE_A),
                writing(Tunes.repeating(List.of(sets(7, 63, 8, 0), sets(), sets(0, 1),
                        sets(8, 0), sets(0, 2)), 1)), "the repeat row is row 1");
    }

    /** An effect on the volume is heard, copy from frame included. After it
     *  the volume is unknown until a row sets it. */
    @Test
    void anEffectOnTheVolumeCountsAsHeard() {
        Row quiet = sets(7, 56, 8, 0);
        assertEquals(List.of("row 5: this row sets" + TONE_A),
                writing(quiet, with(sets(0, 1), Timer.A, start(8, SQUARE)), sets(0, 2),
                        with(sets(0, 3), Timer.A, Tunes.STOP), sets(0, 4), sets(8, 0, 0, 5)));
        assertEquals(List.of(), writing(quiet, with(sets(), Timer.A, Lists.copying(
                Tunes.setting(Register.R8), Prescaler.BY_4, 100, true, true, false, Map.of(),
                new Cut(0, 0))), sets(0, 1), with(sets(), Timer.A, Tunes.STOP)));
    }

    /** A pending start can begin before the next row, so its register counts
     *  as heard while it waits. */
    @Test
    void aPendingStartCountsAsHeard() {
        assertEquals(List.of(), writing(
                with(sets(7, 56, 9, 0), Timer.A, start(8, SQUARE, Prescaler.BY_200, 200, false)),
                with(sets(2, 1), Timer.A, start(9, SQUARE, Prescaler.BY_4, 100, true)),
                sets(2, 2), with(sets(2, 3), Timer.A, Tunes.STOP)));
    }

    /** A volume that a row sets where a source has run out by the estimate is
     *  known by that estimate alone (SPEC.md 6.4). */
    @Test
    void aSourceThatRunsOutIsAnEstimate() {
        Row drum = with(sets(7, 56), Timer.A, start(8, DRUM));
        assertEquals(List.of("rows 1 to 2: 2 of them set" + TONE_A + RECKONED),
                writing(drum, sets(8, 0, 0, 1), sets(0, 2)));
        assertEquals(List.of("row 1: this row sets" + TONE_A),
                writing(with(sets(7, 57), Timer.A, start(8, DRUM)), sets(8, 0, 0, 1)),
                "R7 has the tone off too, and that is certain");
        assertEquals(List.of("row 2: this row sets" + TONE_A),
                writing(drum, with(sets(8, 0), Timer.A, Tunes.STOP), sets(0, 2)),
                "the drum has a stop");
    }

    /** An effect on the period of a silent tone breaks the rule too, with one
     *  line for each timer (rule 5(d)). */
    @Test
    void anEffectOnTheTonePeriodIsOneLine() {
        assertEquals(List.of("rows 1 to 2: Timer B runs on R0 in 2 of them while voice A has"
                        + " volume 0 or its tone off"),
                writing(sets(7, 56, 8, 0), with(sets(), Timer.B, start(0, LOW)), sets(),
                        with(sets(), Timer.B, Tunes.STOP)));
        assertEquals(List.of("row 1: Timer C runs on R3 while voice B has volume 0 or its tone"
                        + " off" + RECKONED),
                writing(sets(7, 56, 9, 0), with(sets(), Timer.C,
                        start(3, Tunes.once("one", List.of(1)))), sets()));
    }

    /** Row 0, the repeat row, the last row of a tune that plays once, and a
     *  row that syncs the voice are exempt (rule 5(e)). */
    @Test
    void theRowsThatSetUpTheChipAreExempt() {
        Row all = sets(0, 1, 6, 2, 7, 63, 8, 0);
        assertEquals(List.of(), writing(all, sets()));
        assertEquals(List.of(), writing(Tunes.repeating(List.of(sets(), all, sets()), 1)));
        assertEquals(List.of(), writing(Tunes.once(List.of(sets(), sets(), all))));
        assertEquals(List.of("row 1: this row sets" + TONE_A, "row 1: this row sets" + NOISE),
                writing(sets(), all), "the last row of a tune that repeats");
        Row syncs = new Row(Map.of(Register.R0, 1, Register.R6, 2), Map.of(), Set.of(Voice.A),
                Map.of(), Set.of(), Set.of());
        assertEquals(List.of("row 1: this row sets" + NOISE), writing(all, syncs),
                "a sync is of the tone alone");
    }

    /** A deferred start begins at a switch that is an estimate. The effect
     *  before it can still run on the volume, so the value that a row sets
     *  there is an estimate too (SPEC.md 6.3). */
    @Test
    void theVolumeOfAnEffectThatADeferredStartReplacesIsAnEstimate() {
        Source long16 = Tunes.repeating("wave", List.of(15, 0, 15, 0, 15, 0, 15, 0, 15, 0, 15,
                0, 15, 0, 15, 0), 0);
        Source once = Tunes.once("once", java.util.Collections.nCopies(20, 15));
        Row slower = with(sets(), Timer.A, Tunes.bend(Prescaler.BY_200, 0));
        Operation second = start(9, SQUARE, Prescaler.BY_50, 255, true);
        String estimate = "row 8: this row sets" + TONE_A + RECKONED;
        assertEquals(List.of(estimate), writing(replaces(start(8, long16, Prescaler.BY_50, 255,
                false), 1, second, slower)), "a source that repeats");
        assertEquals(List.of(estimate), writing(replaces(start(8, once, Prescaler.BY_50, 100,
                false), 5, second, slower)), "a source that has run out by the estimate");
        assertEquals(List.of("row 8: this row sets" + TONE_A), writing(replaces(start(8, long16,
                Prescaler.BY_50, 255, false), 1, start(9, SQUARE, Prescaler.BY_50, 255, false),
                slower)), "a start that is not deferred");
    }

    /** Sixteen rows that play once: a start on row 0, another one on row
     *  {@code at}, the change on row 2, the volume 0 on row 7, and a period
     *  on row 8. */
    private static Table<Row> replaces(Operation first, int at, Operation second, Row change) {
        List<Row> rows = new java.util.ArrayList<>(java.util.Collections.nCopies(16, sets()));
        rows.set(0, with(sets(7, 62), Timer.A, first));
        rows.set(2, change);
        rows.set(at, with(sets(), Timer.A, second));
        rows.set(7, sets(8, 0));
        rows.set(8, sets(0, 100));
        return Tunes.once(rows);
    }
}
