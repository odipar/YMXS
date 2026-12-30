package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Metadata;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Tune;

/**
 * Tests {@link Tunes#lean}, which leaves out a field that its timer has
 * already in every pass. After each row the timers must keep the same values
 * as before (SPEC.md 1.7).
 */
final class LeanTest {

    private static final Source SQUARE = Tunes.repeating("square", List.of(12, 0), 0);
    private static final Source FOUR = Tunes.repeating("four", List.of(1, 2, 3, 4), 0);

    private static Start start(int source, Register on, int count, Cut cut,
                               Map<Register, Integer> mapping) {
        return Tunes.starting(source, Tunes.setting(on), Prescaler.BY_4, count, false, false,
                false, mapping, cut);
    }

    private static Row row(Operation operation) {
        return new Row(Map.of(), Map.of(Timer.A, operation), Set.of(), Map.of(), Set.of(), Set.of());
    }

    private static Row none() {
        return new Row(Map.of(), Map.of(), Set.of(), Map.of(), Set.of(), Set.of());
    }

    private static Tune tune(int repeat, Row... rows) {
        return new Tune(new Metadata("a tune", "", "a test"), 50, List.of(SQUARE, FOUR), List.of(),
                new Table<>(List.of(rows), OptionalInt.of(repeat)));
    }

    private static Operation at(Tune tune, int row) {
        return java.util.Objects.requireNonNull(
                Tunes.rows(tune).get(row).operations().get(Timer.A));
    }

    /** The rows of the first pass, and then those of the loop. */
    private static List<Row> passes(Tune tune) {
        List<Row> rows = new ArrayList<>(Tunes.rows(tune));
        rows.addAll(Tunes.rows(tune).subList(tune.table().repeat().orElseThrow(),
                rows.size()));
        return rows;
    }

    @Test
    void theValuesKeptAfterEveryRowAreThoseOfTheTune() {
        Tune full = tune(2,
                row(start(1, Register.R8, 100, Tunes.whole(SQUARE), Map.of())),
                row(Tunes.retune(Prescaler.BY_4, 100, false, false)),
                row(Tunes.retune(Prescaler.BY_4, 90, false, false)),
                row(start(2, Register.R8, 90, Tunes.whole(FOUR), Map.of(Register.R8, 0))),
                row(start(2, Register.R9, 90, new Cut(1, 2), Map.of())),
                row(Tunes.retune(Prescaler.BY_10, 90, false, false)));
        Tune lean = Tunes.lean(full);
        assertEquals(Tunes.kept(passes(full)), Tunes.kept(passes(lean)));
        assertTrue(Tunes.rows(lean).get(1).operations().isEmpty(),
                "a change of the values the timer keeps leaves the timer as it is");
        Start four = assertInstanceOf(Start.class, at(lean, 3));
        assertEquals(Optional.of(Tunes.setting(Register.R8)), four.target(),
                "the loop reaches row 3 on the target R9 of row 4");
        assertEquals(Optional.empty(), four.change().prescaler());
        assertEquals(OptionalInt.empty(), four.change().count());
        assertEquals(Map.of(), four.change().mapping(), "the identity the timer keeps");
        assertEquals(Optional.empty(), four.change().cut(), "the whole table of the source");
        Start moved = assertInstanceOf(Start.class, at(lean, 4));
        assertEquals(Optional.of(Tunes.setting(Register.R9)), moved.target());
        assertEquals(Optional.of(new Cut(1, 2)), moved.change().cut());
    }

    @Test
    void aValueTheLoopEntersWithAnotherStays() {
        Tune lean = Tunes.lean(tune(1,
                row(start(1, Register.R8, 100, Tunes.whole(SQUARE), Map.of())),
                none(),
                row(start(1, Register.R8, 100, Tunes.whole(SQUARE), Map.of())),
                row(Tunes.retune(Prescaler.BY_4, 80, false, false))));
        Start again = assertInstanceOf(Start.class, at(lean, 2));
        assertEquals(Optional.empty(), again.target());
        assertEquals(Optional.empty(), again.change().prescaler());
        assertEquals(OptionalInt.of(100), again.change().count(),
                "the loop reaches row 2 at the count 80 of row 3");
        Change bend = assertInstanceOf(Change.class, at(lean, 3));
        assertEquals(Optional.empty(), bend.prescaler());
        assertEquals(OptionalInt.of(80), bend.count());
    }

    @Test
    void aChangeAtTheRepeatRowKeepsItsRate() {
        Change same = Tunes.retune(Prescaler.BY_4, 100, false, false);
        Tune lean = Tunes.lean(tune(2,
                row(start(1, Register.R8, 100, Tunes.whole(SQUARE), Map.of())),
                none(),
                row(same),
                none()));
        assertEquals(same, at(lean, 2), "rule 1(d) reads a change of the rate there");
    }

    /** A deferred start of the square, with the values of a full start. */
    private static Start deferred(int count, Map<Register, Integer> mapping) {
        return Tunes.starting(1, Tunes.setting(Register.R8), Prescaler.BY_4, count, true, true,
                true, mapping, Tunes.whole(SQUARE));
    }

    /** The timer keeps the values of the deferred start, and the effect that
     *  still runs has those of the start before it (SPEC.md 3.5.5). */
    @Test
    void aChangeAfterADeferredStartStays() {
        Change count = Tunes.retune(Prescaler.BY_4, 50, false, false);
        Change mapping = Tunes.remap(Map.of(Register.R8, 1));
        Tune lean = Tunes.lean(new Tune(new Metadata("a tune", "", "a test"), 50,
                List.of(SQUARE, FOUR),
                List.of(new YMXS.Transformation("half", List.of(0, 0, 1, 1, 2, 2, 3, 3, 4, 4,
                        5, 5, 6, 6, 7, 7))),
                new Table<>(List.of(
                        row(start(2, Register.R8, 250, Tunes.whole(FOUR), Map.of())),
                        row(deferred(50, Map.of(Register.R8, 1))),
                        row(count),
                        row(mapping),
                        row(new YMXS.Stop()),
                        row(start(2, Register.R8, 50, Tunes.whole(FOUR), Map.of())),
                        row(count)), OptionalInt.empty())));
        assertEquals(count, at(lean, 2));
        assertEquals(mapping, at(lean, 3));
        assertTrue(Tunes.rows(lean).get(6).operations().isEmpty(),
                "the start of row 5 is not deferred, so the timer keeps the values it has");
    }

    /** The deferred start of the last row can wait in the loop too. */
    @Test
    void aChangeInTheLoopAfterADeferredStartStays() {
        Change same = Tunes.retune(Prescaler.BY_4, 50, false, false);
        Tune lean = Tunes.lean(tune(1,
                row(start(1, Register.R8, 50, Tunes.whole(SQUARE), Map.of())),
                none(),
                row(same),
                row(Tunes.retune(Prescaler.BY_4, 60, false, false)),
                row(deferred(50, Map.of()))));
        assertEquals(same, at(lean, 2), "the loop reaches row 2 with the count 60 of row 3");
    }
}
