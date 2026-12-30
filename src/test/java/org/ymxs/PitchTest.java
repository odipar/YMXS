package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Detune;
import org.ymxs.YMXS.Metadata;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.PitchBuzzer;
import org.ymxs.YMXS.PitchTone;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Scale;
import org.ymxs.YMXS.SetTone;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/** Tests the scales, the pitch targets, their two fields and their two parts of
 *  a mapping (SPEC.md 3.10). The Go test {@code ymxs/pitch_test.go} has the
 *  same numbers. */
final class PitchTest {

    /** Compares every entry of a few scales with the curve, and their sum
     *  with that of the Go function. */
    @Test
    void periods() {
        sums(new Scale(268_369_920, 128), 1_742_851_929);
        sums(new Scale(250_478_592, 512), 392_114_824);
        sums(new Scale(268_402_687, 2_048), 1_706_162_516);
        sums(new Scale(2_147_483_647, 16_384), 584_237_537);
        sums(new Scale(1, 256), 0);
    }

    private static void sums(Scale scale, int sum) {
        int[] periods = Tunes.periods(scale, Tunes.LAST_NOTE + 1);
        int found = 0;
        for (int k = 0; k < periods.length; k++) {
            found = 31 * found + periods[k] & 0x7FFF_FFFF;
            double curve = scale.period() / 65_536.0 * Math.pow(2, -(double) k / scale.octave());
            assertEquals(curve, periods[k], 0.8, "entry " + k + " of " + scale);
        }
        assertEquals(sum, found, "the entries of " + scale);
        assertArrayEquals(Arrays.copyOf(periods, 100), Tunes.periods(scale, 100),
                "the first 100 entries alone");
    }

    /** The width, the limits and the registers of the pitch targets. */
    @Test
    void targets() {
        target(31, "pitchToneA", List.of(15), List.of(Register.R0, Register.R1));
        target(32, "pitchToneB", List.of(15), List.of(Register.R2, Register.R3));
        target(33, "pitchToneC", List.of(15), List.of(Register.R4, Register.R5));
        target(34, "pitchBuzzer", List.of(15, 15),
                List.of(Register.R11, Register.R12, Register.R13));
        assertFalse(Tunes.isPitch(new SetTone(Voice.A, false)));
    }

    private static void target(int number, String name, List<Integer> mosts,
            List<Register> registers) {
        Target target = Tunes.target(number);
        assertEquals(number, Tunes.number(target));
        assertEquals(name, Tunes.name(target));
        assertEquals(mosts, Tunes.mosts(target));
        assertEquals(mosts.size(), Tunes.columns(target));
        assertEquals(registers, Tunes.registers(target));
        assertTrue(Tunes.isPitch(target));
    }

    /** Follows the note and the detune of a timer through a start, two
     *  changes and a stop, and leaves out the ones that it has already. */
    @Test
    void fields() {
        Row start = row(new Start(1, Optional.of(new PitchTone(Voice.B)), false,
                new Change(Optional.of(Prescaler.BY_4), OptionalInt.of(100), Map.of(),
                        Optional.empty(), OptionalInt.of(700), OptionalInt.of(2), false, true)));
        Row change = row(new Change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.empty(), OptionalInt.of(710), OptionalInt.of(2), false, false));
        Tune tune = new Tune(new Metadata("", "", ""), 50,
                List.of(Tunes.repeating("triangle", List.of(0, 1, 2, 1), 0)), List.of(),
                Tunes.repeating(List.of(start, change, change, row(Tunes.STOP)), 0),
                Optional.of(new Scale(250_478_592, 512)), Optional.empty(),
                List.of(new Detune("flat", List.of(0, 0, 0)),
                        new Detune("up", List.of(0, 20, 40))));
        Tunes.Kept kept = Objects.requireNonNull(
                Tunes.kept(Tunes.rows(tune)).get(3).get(Timer.A));
        assertEquals(OptionalInt.of(710), kept.note());
        assertEquals(OptionalInt.of(2), kept.detune());
        List<Row> lean = Tunes.rows(Tunes.lean(tune));
        Change one = assertInstanceOf(Change.class, lean.get(1).operations().get(Timer.A));
        assertEquals(OptionalInt.of(710), one.note());
        assertEquals(OptionalInt.empty(), one.detune());
        assertNull(lean.get(2).operations().get(Timer.A),
                "row 2 changes a field that the timer has already");
        assertTrue(Tunes.pitches(tune));
        assertTrue(Tunes.pitches(plain(change)));
        assertFalse(Tunes.pitches(plain(row(Tunes.STOP))));
    }

    /** Follows the level part and the shape part of a timer through a start,
     *  three changes and a stop, and leaves out the ones that it has already.
     *  Both are the identity before a row sets them. */
    @Test
    void parts() {
        Row start = row(new Start(1, Optional.of(new PitchBuzzer()), false,
                new Change(Optional.of(Prescaler.BY_4), OptionalInt.of(100), Map.of(),
                        Optional.empty(), OptionalInt.of(700), OptionalInt.of(1),
                        OptionalInt.of(0), OptionalInt.of(2), false, true)));
        List<Row> rows = List.of(start, row(parts(OptionalInt.of(1), OptionalInt.empty())),
                row(parts(OptionalInt.of(1), OptionalInt.of(2))),
                row(parts(OptionalInt.of(0), OptionalInt.empty())), row(Tunes.STOP));
        Tune tune = new Tune(new Metadata("", "", ""), 50,
                List.of(new Source("buzzer", Tunes.repeating(List.of(List.of(0, 1)), 0))),
                List.of(new Transformation("down", List.of(2, 1, 0)),
                        new Transformation("other", List.of(8, 10))),
                Tunes.repeating(rows, 0), Optional.empty(),
                Optional.of(new Scale(15_654_912, 512)),
                List.of(new Detune("up", List.of(0, 20, 40))));
        List<Integer> levels = new ArrayList<>();
        List<Integer> shapes = new ArrayList<>();
        for (Map<Timer, Tunes.Kept> row : Tunes.kept(rows)) {
            Tunes.Kept kept = Objects.requireNonNull(row.get(Timer.A));
            levels.add(Tunes.level(tune, kept, List.of(0, 1)));
            shapes.add(Tunes.shape(tune, kept, List.of(0, 1)));
        }
        assertEquals(List.of(0, 2, 2, 0, 0), levels, "through the parts 0, 1, 1, 0 and 0");
        assertEquals(List.of(10, 10, 10, 10, 10), shapes, "through part 2");
        assertEquals(1, Tunes.shape(tune, Tunes.Kept.NONE, List.of(0, 1)));
        List<Row> lean = Tunes.rows(Tunes.lean(tune));
        Change first = assertInstanceOf(Start.class,
                lean.get(0).operations().get(Timer.A)).change();
        assertEquals(OptionalInt.empty(), first.levelPart(), "the identity in both passes");
        assertEquals(OptionalInt.of(2), first.shapePart());
        assertEquals(parts(OptionalInt.of(1), OptionalInt.empty()),
                lean.get(1).operations().get(Timer.A));
        assertNull(lean.get(2).operations().get(Timer.A),
                "row 2 sets two parts that the timer has already");
        assertEquals(parts(OptionalInt.of(0), OptionalInt.empty()),
                lean.get(3).operations().get(Timer.A));
        assertTrue(Tunes.mapsPitches(tune));
        assertTrue(Tunes.mapsPitches(plain(rows.get(3))) && Tunes.pitches(plain(rows.get(3))),
                "a change of the level part to 0 is one");
        Change note = new Change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.empty(), OptionalInt.of(710), OptionalInt.empty(), false, false);
        assertFalse(Tunes.mapsPitches(plain(row(note))));
    }

    private static Change parts(OptionalInt level, OptionalInt shape) {
        return new Change(Optional.empty(), OptionalInt.empty(), Map.of(), Optional.empty(),
                OptionalInt.empty(), OptionalInt.empty(), level, shape, false, false);
    }

    private static Tune plain(Row row) {
        return new Tune(new Metadata("", "", ""), 50, List.of(), List.of(),
                Tunes.once(List.of(row)));
    }

    private static Row row(Operation operation) {
        return new Row(Map.of(), Map.of(Timer.A, operation), Set.of(), Map.of(), Set.of(),
                Set.of());
    }
}
