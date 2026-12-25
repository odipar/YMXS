package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.ymxs.SilentTest.DRUM;
import static org.ymxs.SilentTest.LOW;
import static org.ymxs.SilentTest.SQUARE;
import static org.ymxs.SilentTest.sets;
import static org.ymxs.SilentTest.start;
import static org.ymxs.SilentTest.with;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * Tests the filter for rule 5 of SPEC.md 6 (doc/tools.md 3.9). The cases are
 * those of {@code go/check/unheard_test.go}, which also has a test with
 * generated tunes. ParityTest compares the two trees on other generated
 * tunes ({@link Generated}).
 */
final class UnheardTest {

    /** Filters a tune and compares the registers of its rows, each written as
     *  "0:100 8:0", and the number of values that were left out. */
    private static void heard(String named, Table<Row> table, int left, String... want) {
        Tune tune = Lists.tune(50, table);
        assertEquals(List.of(), Check.of(tune), named);
        Unheard.Filtered got = Unheard.of(tune);
        assertEquals(List.of(want), registers(got.tune()), named);
        assertEquals(left, got.left(), named);
        assertEquals(new Unheard.Filtered(got.tune(), 0), Unheard.of(got.tune()),
                named + ", a second time");
    }

    /** The registers of each row as text. */
    private static List<String> registers(Tune tune) {
        return tune.table().rows().stream().map(row -> Tunes.registers(row).entrySet().stream()
                .map(one -> Chip.number(one.getKey()) + ":" + one.getValue())
                .collect(Collectors.joining(" "))).toList();
    }

    /** These rows, repeating to row 0. */
    private static Table<Row> loop(Row... rows) {
        return Tunes.repeating(List.of(rows), 0);
    }

    @Test
    void theRowAfterASilenceSetsThePeriod() {
        heard("volume 0", loop(sets(0, 1, 1, 2, 7, 56, 8, 0), sets(0, 100), sets(0, 101, 1, 3),
                sets(), sets(8, 12), sets(0, 90)), 3,
                "0:1 1:2 7:56 8:0", "", "", "", "0:101 1:3 8:12", "0:90");
        heard("the tone off, from the row that turns it off", loop(sets(2, 1, 3, 1, 7, 56, 9, 9),
                sets(2, 5, 7, 58), sets(2, 6), sets(7, 56)), 2,
                "2:1 3:1 7:56 9:9", "7:58", "", "2:6 7:56");
        heard("a row that sets the period itself",
                loop(sets(4, 1, 7, 60), sets(4, 2, 5, 3), sets(4, 9, 7, 56)), 2,
                "4:1 7:60", "", "4:9 5:3 7:56");
        heard("a period that comes back to the value from before the silence",
                loop(sets(0, 1, 7, 57), sets(0, 2), sets(0, 1), sets(7, 56)), 2,
                "0:1 7:57", "", "", "7:56");
        heard("a row that sets the value from before the silence again",
                loop(sets(0, 1, 7, 57), sets(0, 2), sets(0, 1, 7, 56), sets(0, 1)), 2,
                "0:1 7:57", "", "7:56", "0:1");
        heard("a period that no row has set before",
                loop(sets(7, 57), sets(0, 2), sets(7, 56), sets(0, 1)), 1,
                "7:57", "", "0:2 7:56", "0:1");
        heard("no silence", loop(sets(0, 1, 7, 56, 8, 5), sets(0, 2)), 0,
                "0:1 7:56 8:5", "0:2");
    }

    @Test
    void theNoisePeriodIsLeftOutWhereNoVoiceHasNoise() {
        heard("voice A alone has noise", loop(sets(6, 1, 7, 0b110111, 8, 12), sets(6, 4),
                sets(6, 5, 8, 0), sets(6, 7), sets(8, 3)), 2,
                "6:1 7:55 8:12", "6:4", "8:0", "", "6:7 8:3");
    }

    /** The repeat row sets a value that the end of the tune left out, where
     *  the first pass has the same value there. Otherwise the last value
     *  stays. */
    @Test
    void aPeriodAtTheRepeatRowIsRightInEachPass() {
        heard("the repeat row sets the period", loop(sets(0, 1, 7, 56, 8, 9), sets(0, 5, 8, 0),
                sets(0, 6)), 2,
                "0:1 7:56 8:9", "8:0", "");
        heard("both passes come to it with one value", Tunes.repeating(List.of(
                sets(0, 6, 7, 56, 8, 9), sets(8, 9), sets(0, 5, 8, 0), sets(0, 6)), 1), 2,
                "0:6 7:56 8:9", "8:9", "8:0", "");
        heard("the last row leaves another value than the first pass has",
                Tunes.repeating(List.of(sets(0, 1, 7, 56, 8, 9), sets(8, 9), sets(0, 5, 8, 0),
                        sets(0, 6)), 1), 1,
                "0:1 7:56 8:9", "8:9", "8:0", "0:6");
        heard("a silence before the repeat row, and the same value at the end",
                Tunes.repeating(List.of(sets(0, 1, 7, 57), sets(0, 2), sets(0, 6), sets(7, 56),
                        sets(0, 5), sets(0, 6)), 3), 2,
                "0:1 7:57", "", "", "0:6 7:56", "0:5", "0:6");
        heard("a silence before the repeat row, and another value at the end",
                Tunes.repeating(List.of(sets(0, 1, 7, 57), sets(0, 2), sets(0, 6), sets(7, 56),
                        sets(0, 5)), 3), 1,
                "0:1 7:57", "", "0:6", "7:56", "0:5");
        heard("after the repeat row the value can be that of the last row",
                Tunes.repeating(List.of(sets(0, 1, 7, 56), sets(7, 57), sets(0, 2), sets(0, 1),
                        sets(7, 56), sets(0, 3)), 1), 2,
                "0:1 7:56", "7:57", "", "", "0:1 7:56", "0:3");
    }

    @Test
    void theLastRowOfATuneThatPlaysOnceKeepsItsValues() {
        heard("silent", Tunes.once(List.of(sets(0, 1, 7, 56, 8, 0), sets(0, 2), sets(1, 1))), 1,
                "0:1 7:56 8:0", "", "1:1");
        heard("heard", Tunes.once(List.of(sets(0, 1, 7, 56, 8, 0), sets(0, 2), sets(8, 1))), 1,
                "0:1 7:56 8:0", "", "0:2 8:1");
    }

    /** A sync has the period of its row (SPEC.md 3.9.3). */
    @Test
    void aRowThatSyncsTheVoiceKeepsItsPeriod() {
        Row syncs = new Row(Map.of(Register.R1, 4), Map.of(), Set.of(Voice.A), Map.of(),
                Set.of(), Set.of());
        heard("voice A", loop(sets(0, 1, 7, 57), sets(0, 2), syncs, sets(0, 3)), 2,
                "0:1 7:57", "", "0:2 1:4", "");
    }

    /** An effect on the period can read the value of the frame, so its rows
     *  keep their values. The last value before them stays too. */
    @Test
    void thePeriodOfAnEffectStays() {
        Operation copying = Lists.copying(Tunes.setting(Register.R0), Prescaler.BY_4, 100, true,
                true, false, Map.of(), new Cut(0, 0));
        heard("copy from frame", loop(sets(0, 1, 7, 57), sets(0, 2), sets(0, 3),
                with(sets(0, 4), Timer.A, copying), sets(0, 5),
                with(sets(0, 6), Timer.A, Tunes.STOP), sets(0, 7), sets(7, 56)), 3,
                "0:1 7:57", "", "0:3", "0:4", "0:5", "", "", "0:7 7:56");
        heard("copy from frame, and the tone is heard", loop(sets(0, 1, 7, 57), sets(0, 2),
                sets(0, 3), with(sets(0, 4, 7, 56), Timer.A, copying),
                with(sets(), Timer.A, Tunes.STOP)), 1,
                "0:1 7:57", "", "0:3", "0:4 7:56", "");
        heard("a source, where its row does not set the period", loop(sets(0, 1, 7, 57),
                sets(0, 2), sets(0, 3), with(sets(), Timer.B, start(0, LOW)),
                with(sets(0, 6), Timer.B, Tunes.STOP), sets(7, 56)), 2,
                "0:1 7:57", "", "0:3", "", "", "0:6 7:56");
        // The source on R9 has eight rows and one or two ticks a frame.
        heard("a start that waits", loop(with(sets(0, 1, 7, 57), Timer.A, start(9,
                Tunes.once("long", List.of(1, 2, 3, 4, 5, 6, 7, 8)), Prescaler.BY_200, 200,
                false)), sets(0, 2), with(sets(0, 3), Timer.A, start(0, LOW, Prescaler.BY_4,
                100, true)), sets(0, 4), with(sets(0, 5), Timer.A, Tunes.STOP), sets(7, 56)), 2,
                "0:1 7:57", "", "0:3", "0:4", "", "0:5 7:56");
    }

    /** An effect on the volume that no row stops goes on after the last row.
     *  In the next pass the voice is then heard in rows where it was silent
     *  before. */
    @Test
    void anEffectFromTheLastRowsIsHeardInTheNextPass() {
        heard("a square", loop(sets(0, 1, 7, 56, 8, 0), sets(0, 2),
                with(sets(), Timer.A, start(8, SQUARE))), 0,
                "0:1 7:56 8:0", "0:2", "");
        heard("a square that the repeat row stops", loop(
                with(sets(0, 1, 7, 56, 8, 0), Timer.A, Tunes.STOP), sets(0, 2),
                with(sets(), Timer.A, start(8, SQUARE))), 1,
                "0:1 7:56 8:0", "", "0:2");
    }

    /** The first tick of a source can come after the row of its start, and a
     *  start that waits can begin before the estimate. The value of the source
     *  then stays in the chip, and the filter keeps the values of the rows
     *  after it. */
    @Test
    void aPeriodStaysWhereASourceCanStillWriteIt() {
        Source period = Tunes.once("period", List.of(150));
        Row first = with(sets(0, 100, 7, 62, 8, 12, 9, 0), Timer.A,
                start(9, SQUARE, Prescaler.BY_200, 0, false));
        heard("a start without timerReset", Tunes.once(List.of(first,
                with(sets(), Timer.A, Lists.start(Tunes.setting(Register.R0), period,
                        Tunes.retune(Prescaler.BY_200, 1, false, true), false, Map.of())),
                sets(0, 50), sets(0, 50, 7, 63), sets(7, 62), sets(7, 63))), 0,
                "0:100 7:62 8:12 9:0", "", "0:50", "0:50 7:63", "7:62", "7:63");
        heard("a start that waits, and one that replaces it", Tunes.once(List.of(first,
                sets(), sets(), with(sets(), Timer.A,
                        start(0, period, Prescaler.BY_200, 0, true)), sets(),
                with(sets(0, 50), Timer.A, start(9, SQUARE, Prescaler.BY_200, 0, true)),
                sets(0, 50, 7, 63), sets(7, 62), sets(7, 63))), 0,
                "0:100 7:62 8:12 9:0", "", "", "", "", "0:50", "0:50 7:63", "7:62", "7:63");
    }

    /** A tune in which a drum on R8 starts in row 0 and ends before row 4, by
     *  the rate of its start. */
    private static Table<Row> plays(Row second, Row third, Row fourth, Row sixth) {
        return loop(with(sets(0, 1, 7, 56), Timer.A, start(8, DRUM, Prescaler.BY_200, 200,
                false)), second, third, fourth, sets(8, 0, 0, 2), sixth, sets(0, 4), sets(8, 9));
    }

    /** The end of a source that plays once is estimated from the rate of its
     *  start. After a change it can come later, so the effect then counts as
     *  heard up to a stop. */
    @Test
    void aChangedEffectIsHeardUpToItsStop() {
        Row slower = with(sets(), Timer.A, Tunes.retune(Prescaler.BY_200, 0, false, false));
        Row waits = with(sets(), Timer.A, start(9, SQUARE, Prescaler.BY_4, 100, true));
        heard("no change", plays(sets(), sets(), sets(), sets(0, 3)), 3,
                "0:1 7:56", "", "", "", "8:0", "", "", "0:4 8:9");
        heard("a start in row 2 that waits", plays(sets(), waits, sets(), sets(0, 3)), 3,
                "0:1 7:56", "", "", "", "8:0", "", "", "0:4 8:9");
        heard("a change in row 1", plays(slower, sets(), sets(), sets(0, 3)), 0,
                "0:1 7:56", "", "", "", "0:2 8:0", "0:3", "0:4", "8:9");
        heard("a change in row 1 and a start in row 2 that waits",
                plays(slower, waits, sets(), sets(0, 3)), 0,
                "0:1 7:56", "", "", "", "0:2 8:0", "0:3", "0:4", "8:9");
        heard("a change in row 3, after the start that waits",
                plays(sets(), waits, slower, sets(0, 3)), 0,
                "0:1 7:56", "", "", "", "0:2 8:0", "0:3", "0:4", "8:9");
        heard("a change in row 1, and a stop in row 5",
                plays(slower, sets(), sets(), with(sets(0, 3, 8, 0), Timer.A, Tunes.STOP)), 2,
                "0:1 7:56", "", "", "", "0:2 8:0", "8:0", "", "0:4 8:9");
    }

    @Test
    void theTuneOfTheCallerStaysTheSame() {
        Tune tune = Lists.tune(50, loop(sets(0, 1, 7, 57), sets(0, 2), sets(7, 56)));
        List<String> before = registers(tune);
        Unheard.of(tune);
        assertEquals(before, registers(tune));
    }
}
