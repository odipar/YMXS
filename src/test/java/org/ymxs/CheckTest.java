package org.ymxs;

import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.IntUnaryOperator;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.SetTone;
import org.ymxs.YMXS.SyncTone;
import org.ymxs.YMXS.Single;
import org.ymxs.YMXS.OneConnection;
import org.ymxs.YMXS.OneTarget;
import org.ymxs.YMXS.CopyFromFrame;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Mapping;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * The rules a structure must satisfy, and the fault reported where it does
 * not.
 *
 * <p>The records perform no check, so a structure is as it was built and
 * this reads it. One call reports every fault in a tune rather than the
 * first.
 */
final class CheckTest {

    /** A tune with four things wrong: the rate, a register value, a count,
     *  and a source whose values are past what fits the target. */
    private static Tune broken() {
        Single loud = Tunes.repeating("loud", List.of(200, 0), 0);
        return new Tune("", "", "", 0, Tunes.repeating(List.of(
                Tunes.row(Map.of(Register.R8, 99)),
                new Row(Map.of(), Map.of(Timer.A,
                        Tunes.start(new OneConnection(Tunes.setting(Register.R8), loud), Tunes.retune(Prescaler.BY_4, 400, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of())), 0));
    }

    @Test
    void oneCallNamesEverythingThatIsWrong() {
        assertEquals(List.of(
                "a rate of 0: a player is called at least once a second",
                "row 0: R8 is 0 to 31, and this row sets it to 99",
                "row 1: Timer A: a count of 400: a timer's data register is a byte,"
                        + " 0 to 255, and 0 counts 256",
                "row 1: Timer A: a source on setR8 whose row 0 is 200,"
                        + " and the target is 0 to 31"),
                Check.of(broken()));
    }

    @Test
    void aTuneWithNoFaultInItIsPassedInSilence() {
        Tune tune = new Tune("a tune", "", "", 50, Tunes.repeating(List.of(
                Tunes.row(Map.of(Register.R8, 15)), Tunes.EMPTY), 0));
        assertEquals(List.of(), Check.of(tune));
        assertEquals(List.of(), Check.of(Tunes.multi(tune)));
    }

    @Test
    void mustThrowsWithAllOfItRatherThanTheFirst() {
        IllegalArgumentException no = assertThrows(IllegalArgumentException.class,
                () -> Check.must(broken()));
        String said = String.valueOf(no.getMessage());
        assertEquals(4, said.lines().count(), said);
        assertTrue(said.contains("a rate of 0") && said.contains("a count of 400"), said);
    }

    @Test
    void aMultiNamesWhichTuneIsWrong() {
        List<String> said = Check.of(new YMXS.Multi(List.of(broken())));
        assertTrue(said.get(0).startsWith("tune 1: "), said.toString());
        assertEquals(4, said.size(), said.toString());
    }

    @Test
    void aMultiOfNoTunesIsSaidToBeOne() {
        assertEquals(List.of("a multi of no tunes: a host plays one"),
                Check.of(new YMXS.Multi(List.of())));
    }

    // ------------------------------------- the rules of SPEC.md 6

    private static final Single SQUARE = Tunes.repeating("square", List.of(15, 0), 0);
    private static final Single OTHER = Tunes.repeating("other", List.of(12, 0), 0);
    private static final Single LONGER = Tunes.repeating("longer", List.of(15, 8, 0), 0);
    private static final Single DRUM = Tunes.once("drum", List.of(8, 12, 15, 13));

    /** The suffix of a line that rests on the reckoning (SPEC.md 6.4). */
    private static final String RECKONED = ", which rests on how long a source that plays"
            + " once runs, reckoned from its rate";

    /** A tune of these rows, at 50 Hz, repeating to row 0. */
    private static Tune of(Row... rows) {
        return new Tune("", "", "", 50, Tunes.repeating(List.of(rows), 0));
    }

    private static Row starts(Single source, boolean placeReset) {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.start(new OneConnection(Tunes.setting(Register.R8), source), Tunes.retune(Prescaler.BY_4, 100, true, placeReset), false, Tunes.NO_PARTS)), Set.of(), Map.of());
    }

    @Test
    void aRowThatSetsARegisterAnEffectRunsOnIsSaid() {
        Tune tune = of(starts(SQUARE, true), Tunes.row(Map.of(Register.R8, 12)));
        assertEquals(List.of("row 1: Timer A runs on R8, and this row sets it"),
                Check.writing(tune));
    }

    @Test
    void theRowThatStopsTheEffectMaySetIt() {
        Tune tune = of(starts(SQUARE, true),
                new Row(Map.of(Register.R8, 12), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of()));
        assertEquals(List.of(), Check.writing(tune),
                "the row that stops it sets the register back");
    }

    @Test
    void anEffectOnTheEnvelopeShapeLeavesTheRowFree() {
        Single buzzer = Tunes.repeating("buzzer", List.of(10), 0);
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A, Tunes.start(new OneConnection(Tunes.setting(Register.R13), buzzer), Tunes.retune(Prescaler.BY_4, 100, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of()),
                Tunes.row(Map.of(Register.R13, 9)));
        assertEquals(List.of(), Check.writing(tune),
                "the frame's write to R13 restarts the envelope alongside the ticks'");
    }

    @Test
    void aFirstStartWithThePlaceResetClearReadsRowZero() {
        assertEquals(List.of(), Check.writing(of(starts(SQUARE, false))),
                "every place is row 0 before the first frame (SPEC.md 4.1)");
    }

    @Test
    void aSourceOfTheRowCountBeforeItMayLeaveThePlaceWhereItIs() {
        Tune tune = of(starts(SQUARE, true), starts(OTHER, false));
        assertEquals(List.of(), Check.writing(tune),
                "two sources of two rows on one target: the wave keeps its phase");
    }

    @Test
    void aSourceOfAnotherRowCountTakesThePlaceModuloItsRows() {
        Tune tune = of(starts(SQUARE, true), starts(LONGER, false));
        assertEquals(List.of(), Check.writing(tune),
                "place 1 of two rows is place 1 of three (SPEC.md 3.4.3)");
    }

    @Test
    void aStartOnAnotherTargetKeepsThePlaceToo() {
        Row elsewhere = new Row(Map.of(), Map.of(Timer.A, Tunes.start(new OneConnection(Tunes.setting(Register.R9), OTHER), Tunes.retune(Prescaler.BY_4, 100, true, false), false, Tunes.NO_PARTS)), Set.of(), Map.of());
        Tune tune = of(starts(SQUARE, true), elsewhere);
        assertEquals(List.of(), Check.writing(tune),
                "the place is a row number of the source, on any target");
    }

    /** A start of {@code source} on {@code register} on Timer A, at 2
     *  ticks a frame and both resets set: a source of two rows runs out in
     *  two frames by the reckoning (SPEC.md 6.4). */
    private static Row slow(Register register, Single source, boolean deferred) {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.start(
                new OneConnection(Tunes.setting(register), source),
                Tunes.retune(Prescaler.BY_200, 200, true, true), deferred, Tunes.NO_PARTS)), Set.of(), Map.of());
    }

    /** A deferred start of {@code source} on {@code register} on Timer A, at
     *  one frame for every source of fifteen rows or fewer. */
    private static Row deferring(Register register, Single source) {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.start(
                new OneConnection(Tunes.setting(register), source),
                Tunes.retune(Prescaler.BY_4, 100, true, true), true, Tunes.NO_PARTS)), Set.of(), Map.of());
    }

    /** A deferred start waits for the source it follows to play once: the
     *  square runs on R8 to row 3 by the reckoning, and the drum on R9 from
     *  there (SPEC.md 6.3, 6.4). */
    @Test
    void aDeferredStartBeginsWhereTheEffectBeforeItRunsOut() {
        Tune tune = of(slow(Register.R8, SQUARE, false), deferring(Register.R9, DRUM),
                Tunes.row(Map.of(Register.R8, 12)), Tunes.row(Map.of(Register.R9, 12)),
                Tunes.EMPTY);
        assertEquals(List.of(
                "row 2: Timer A runs on R8, and this row sets it" + RECKONED,
                "row 3: Timer A runs on R9, and this row sets it" + RECKONED),
                Check.writing(tune));
    }

    @Test
    void aDeferredStartOnAnIdleTimerStartsAtItsRow() {
        Tune tune = of(deferring(Register.R8, SQUARE), Tunes.row(Map.of(Register.R8, 12)));
        assertEquals(List.of("row 1: Timer A runs on R8, and this row sets it"),
                Check.writing(tune), "no effect runs to defer it to");
    }

    @Test
    void aStopDiscardsThePendingStart() {
        Tune tune = of(slow(Register.R8, SQUARE, false), deferring(Register.R9, DRUM),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of()),
                Tunes.row(Map.of(Register.R9, 12)));
        assertEquals(List.of(), Check.writing(tune), "the drum never begins");
    }

    @Test
    void aStartDiscardsThePendingStart() {
        Tune tune = of(slow(Register.R8, SQUARE, false), deferring(Register.R9, LONGER),
                slow(Register.R10, DRUM, false), Tunes.row(Map.of(Register.R9, 12)));
        assertEquals(List.of(), Check.writing(tune),
                "the drum replaces the square, and the longer wave never begins");
    }

    @Test
    void aSecondDeferredStartReplacesTheFirst() {
        Tune tune = of(slow(Register.R8, SQUARE, false), deferring(Register.R9, DRUM),
                deferring(Register.R10, DRUM),
                Tunes.row(Map.of(Register.R9, 12, Register.R10, 12)), Tunes.EMPTY);
        assertEquals(List.of("row 3: Timer A runs on R10, and this row sets it" + RECKONED),
                Check.writing(tune));
    }

    @Test
    void aRetuneLeavesTheStartPending() {
        Tune tune = of(slow(Register.R8, SQUARE, false), deferring(Register.R9, DRUM),
                new Row(Map.of(), Map.of(Timer.A, Tunes.bend(Prescaler.BY_200, 190)), Set.of(), Map.of()),
                Tunes.row(Map.of(Register.R9, 12)), Tunes.EMPTY);
        assertEquals(List.of("row 3: Timer A runs on R9, and this row sets it" + RECKONED),
                Check.writing(tune), "the retune is of the square, which still runs");
    }

    /** Two timers on one register meet where the deferred start begins, a
     *  row reckoned from the rate of the effect it follows. */
    @Test
    void aDeferredStartMeetsAnotherTimerWhereItBegins() {
        Row first = new Row(Map.of(), Map.of(
                Timer.A, Tunes.start(new OneConnection(Tunes.setting(Register.R9), OTHER),
                        Tunes.retune(Prescaler.BY_200, 200, true, true), false, Tunes.NO_PARTS),
                Timer.B, Tunes.start(new OneConnection(Tunes.setting(Register.R8), SQUARE),
                        Tunes.retune(Prescaler.BY_4, 100, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of());
        Tune tune = of(first, deferring(Register.R8, DRUM), Tunes.EMPTY, Tunes.EMPTY);
        assertEquals(List.of("row 3: Timer A starts on R8, where Timer B runs: rule 2 leaves"
                + " the order of two timers writing one register to the writer" + RECKONED),
                Check.writing(tune));
    }

    /** A change on an idle timer sets the values the timer keeps and leaves
     *  it idle, a change of the count, of the mapping or of the cut alike:
     *  before the first start, after a stop, and after its source has run
     *  out by the reckoning, every rule is satisfied (SPEC.md 1.7). */
    @Test
    void aChangeOfAnIdleTimerIsWithinEveryRule() {
        Row stop = new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of());
        Row drum = new Row(Map.of(), Map.of(Timer.A, Tunes.start(
                new OneConnection(Tunes.setting(Register.R8), DRUM),
                Tunes.retune(Prescaler.BY_4, 100, true, true), false, Tunes.NO_PARTS)),
                Set.of(), Map.of());
        for (Row change : List.of(new Row(Map.of(), Map.of(Timer.A,
                Tunes.bend(Prescaler.BY_4, 90)), Set.of(), Map.of()), remaps(), recuts(0, 0))) {
            assertEquals(List.of(), Check.writing(of(change)), "before the first start");
            assertEquals(List.of(), Check.writing(of(starts(SQUARE, true), stop, change)),
                    "after a stop");
            assertEquals(List.of(), Check.writing(of(drum, Tunes.EMPTY, change)),
                    "after its source has run out by the reckoning");
        }
    }

    @Test
    void aPlayOnceSourceThatIsOverLeavesTheRegisterToTheRows() {
        // four rows at 4 x 100 are over inside one frame of a 50 Hz tune
        Row start = new Row(Map.of(), Map.of(Timer.A, Tunes.start(new OneConnection(Tunes.setting(Register.R8), DRUM), Tunes.retune(Prescaler.BY_4, 100, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of());
        assertEquals(1, Chip.frames(4, Prescaler.BY_4, 100, 50));
        assertEquals(List.of(), Check.writing(of(start, Tunes.row(Map.of(Register.R8, 12)))),
                "the source has run out, so the register is the rows' again");
    }

    @Test
    void whatRestsOnHowLongAPlayOnceSourceRunsSaysSo() {
        // four rows at 200 x 200 run about four frames of a 50 Hz tune
        Row start = new Row(Map.of(), Map.of(Timer.A, Tunes.start(new OneConnection(Tunes.setting(Register.R8), DRUM), Tunes.retune(Prescaler.BY_200, 200, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of());
        Tune tune = of(start, Tunes.row(Map.of(Register.R8, 12)));
        List<String> said = Check.writing(tune);
        assertEquals(1, said.size(), said.toString());
        assertTrue(said.get(0).endsWith("reckoned from its rate"), said.get(0));
        assertEquals(4, Chip.frames(4, Prescaler.BY_200, 200, 50),
                "the frames the reckoning comes to");
    }

    @Test
    void aTuneThatKeepsTheRulesIsPassedInSilence() {
        Tune tune = of(starts(SQUARE, true), Tunes.EMPTY,
                new Row(Map.of(), Map.of(Timer.A, Tunes.bend(Prescaler.BY_4, 90)), Set.of(), Map.of()),
                new Row(Map.of(Register.R8, 12), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of()));
        assertEquals(List.of(), Check.writing(tune));
    }

    @Test
    void aRateNo68000ServicesIsAnError() {
        // 2,457,600 over 4 x 1 is 614,400 ticks a second
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A,
                Tunes.start(new OneConnection(Tunes.setting(Register.R8), SQUARE), Tunes.retune(Prescaler.BY_4, 1, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of()));
        assertEquals(List.of("row 0: Timer A: a rate of 614400 ticks a second: a 68000 at"
                + " 8 MHz enters an interrupt and leaves it in 64 cycles, so 125000 a"
                + " second is every cycle it has"), Check.of(tune));
        assertEquals(125000, Chip.MOST_TICKS, "the ticks a second the cycles come to");
    }

    @Test
    void theSlowestRateAnEffectRunsAtIsNoError() {
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A,
                Tunes.start(new OneConnection(Tunes.setting(Register.R8), SQUARE), Tunes.retune(Prescaler.BY_200, 0, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of()));
        assertEquals(List.of(), Check.of(tune),
                "prescaler 200 with a count of 0 is 48 ticks a second");
    }

    @Test
    void theRowsOfOneRunAreReportedAsOneLine() {
        Row[] rows = new Row[12];
        rows[0] = starts(SQUARE, true);
        for (int at = 1; at < rows.length; at++) {
            rows[at] = Tunes.row(Map.of(Register.R8, 12));
        }
        assertEquals(List.of("rows 1 to 11: Timer A runs on R8 from row 0, and 11 of them"
                + " set it"), Check.writing(of(rows)));
    }

    @Test
    void aSecondTimerOnOneRegisterIsSaidWhereItStarts() {
        Row second = new Row(Map.of(), Map.of(Timer.B, Tunes.start(new OneConnection(Tunes.setting(Register.R8), OTHER), Tunes.retune(Prescaler.BY_4, 100, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of());
        assertEquals("row 1: Timer B starts on R8, where Timer A runs: rule 2 leaves the"
                + " order of two timers writing one register to the writer",
                Check.writing(of(starts(SQUARE, true), second)).get(0));
    }

    @Test
    void anEffectRunningAtTheWrapIsSaid() {
        assertEquals(List.of("the tune repeats to row 1, and Timer A runs on R8 when its"
                + " last row has played: the wrap resumes with the timer running from the"
                + " pass before"),
                Check.writing(new Tune("", "", "", 50,
                        Tunes.repeating(List.of(starts(SQUARE, true), Tunes.EMPTY), 1))));
        assertEquals(List.of(), Check.writing(of(starts(SQUARE, true))),
                "the row the tune repeats to starts it again");
    }

    @Test
    void aStopOfATimerThisTuneHasNotStartedIsSaid() {
        Row stop = new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of());
        assertEquals(List.of("row 1: Timer A stops an effect this timer has not started"),
                Check.writing(of(Tunes.EMPTY, stop)));
        assertEquals(List.of(), Check.writing(of(stop, Tunes.EMPTY)),
                "the row the tune repeats to stops every effect, started or not");
        assertEquals(List.of(), Check.writing(of(Tunes.EMPTY,
                new Row(Map.of(), Map.of(Timer.A, Tunes.start(new OneConnection(Tunes.setting(Register.R8), DRUM), Tunes.retune(Prescaler.BY_4, 100, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of()), Tunes.EMPTY, stop)),
                "a source that has run out by the reckoning is stopped within rule 3(b)");
    }

    @Test
    void aSourceNoRowStartsIsSaidOfTheFormThatDeclaredIt() {
        Tune tune = of(starts(SQUARE, true));
        assertEquals(List.of(), Check.declared(List.of(SQUARE), tune));
        assertEquals(List.of("source 2, other, is started by no row, and a source a tune"
                + " does not run is dropped where this form is read"),
                Check.declared(List.of(SQUARE, OTHER), tune));
    }

    @Test
    void twoSourcesUnderOneNameAreNoFault() {
        Single twin = Tunes.repeating("square", List.of(12, 0), 0);
        Tune tune = of(starts(SQUARE, true),
                new Row(Map.of(), Map.of(Timer.B, Tunes.start(new OneConnection(Tunes.setting(Register.R9), twin), Tunes.retune(Chip.prescaler(4), 100, true, true), false, Tunes.NO_PARTS)), Set.of(), Map.of()));
        assertEquals(List.of(), Check.declared(List.of(SQUARE, twin), tune),
                "an effect names its source by a number, so two sources may share a name");
    }

    /** The lines SPEC.md 6.6 quotes of the check of that tune, in the
     *  order the clause reports them in. */
    private static List<String> quotedBySpec() throws IOException {
        List<String> lines = java.nio.file.Files.readAllLines(Path.of("doc/SPEC.md"));
        int from = -1;
        for (int at = 0; at < lines.size(); at++) {
            if (lines.get(at).startsWith("**6.6 ")) {
                from = at;
            }
        }
        assertTrue(from >= 0, "SPEC.md has no clause 6.6");
        List<String> said = new ArrayList<>();
        for (int at = from; at < lines.size(); at++) {
            String line = lines.get(at);
            if (line.startsWith("    ") && !line.isBlank()) {
                said.add(line.strip());
            } else if (!said.isEmpty()) {
                break;
            }
        }
        return said;
    }

    @Test
    void everyTuneOfTheDocumentsKeepsTheRulesButTheOneThatDoesNot() throws IOException {
        int read = 0;
        for (Path at : java.nio.file.Files.list(Path.of("doc", "tunes")).sorted().toList()) {
            if (!at.toString().endsWith(".json")) {
                continue;
            }
            read++;
            YMXS.Multi multi = Text.read(java.nio.file.Files.readString(at));
            List<String> said = new ArrayList<>();
            for (Tune tune : multi.tunes()) {
                said.addAll(Check.writing(tune));
            }
            if (at.getFileName().toString().equals("warnings.json")) {
                // four rules broken, six lines, and SPEC.md 6.6 quotes them
                assertEquals(quotedBySpec(), said,
                        at + " reports other lines than SPEC.md 6.6 quotes");
                continue;
            }
            assertEquals(List.of(), said, at + " keeps every rule");
        }
        final int all = read;
        assertTrue(all >= 6, () -> "only " + all + " tunes read; the check is asleep");
    }

    @Test
    void aTableRepeatingPastItsLastRowIsSaid() {
        Tune tune = new Tune("", "", "", 50,
                new YMXS.Table<>(List.of(Tunes.EMPTY), java.util.OptionalInt.of(4)));
        assertEquals(List.of("the tune has 1 rows and repeats to row 4"), Check.of(tune));
    }

    // ------------------------------------- transformations and remaps

    /** A transformation of {@code entries}. */
    private static Transformation transformation(String name, IntUnaryOperator entry,
                                                 int entries) {
        List<Integer> out = new ArrayList<>();
        for (int key = 0; key < entries; key++) {
            out.add(entry.applyAsInt(key));
        }
        return new Transformation(name, out);
    }

    /** A start of {@code source} on {@code target} through {@code mapping},
     *  at 64 ticks a second and both resets set. */
    private static Start mapped(OneTarget target, Single source, YMXS.Mapping mapping) {
        return Tunes.start(new OneConnection(target, source),
                Tunes.retune(Prescaler.BY_200, 192, true, true), false, mapping);
    }

    /** Keys of a byte through a transformation of 256 entries, on a
     *  register of five bits: a key is 0 to the last key of the
     *  transformation on every target, and through the identity the value
     *  is 0 to the register's most (SPEC.md 3.6.5). */
    @Test
    void aKeyAboveTheRegistersMostIsWrittenThroughATransformation() {
        Single keys = Tunes.repeating("keys", List.of(0, 64, 128, 255), 0);
        Transformation levels = transformation("levels", key -> key / 16, 256);
        Tune through = of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), keys, Tunes.mapping(levels))), Set.of(), Map.of()));
        assertEquals(List.of(), Check.of(through), "every key reaches an entry of 0 to 15");
        Tune bare = of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), keys, Tunes.NO_PARTS)), Set.of(), Map.of()));
        assertEquals(List.of(
                "row 0: Timer A: a source on setR8 whose row 1 is 64, and the target is 0 to 31",
                "row 0: Timer A: a source on setR8 whose row 2 is 128, and the target is 0 to"
                        + " 31",
                "row 0: Timer A: a source on setR8 whose row 3 is 255, and the target is 0 to"
                        + " 31"), Check.of(bare), "through the identity a value is a volume");
        Tune past = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8),
                Tunes.repeating("keys", List.of(0, 256), 0), Tunes.mapping(levels))), Set.of(), Map.of()));
        assertEquals(List.of("row 0: Timer A: a source on setR8 whose row 1 is 256, and a key"
                + " is 0 to 255"), Check.of(past));
        Tune loud = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8),
                keys, Tunes.mapping(transformation("same", key -> key, 256)))), Set.of(), Map.of()));
        assertEquals(List.of(
                "row 0: Timer A: value 0 of row 1 maps to 64 on setR8, and the target is 0 to"
                        + " 31",
                "row 0: Timer A: value 0 of row 2 maps to 128 on setR8, and the target is 0 to"
                        + " 31",
                "row 0: Timer A: value 0 of row 3 maps to 255 on setR8, and the target is 0 to"
                        + " 31"), Check.of(loud), "an entry is 0 to the register's most");
    }

    /** Through {@code V15} of 16 entries a key is 0 to 15, its last key,
     *  where through the identity setR8 reads 0 to 31 (SPEC.md 3.6.1,
     *  3.6.5). */
    @Test
    void aKeyAboveTheLastKeyOfATableOf16EntriesIsAnErrorOfAStart() {
        Single keys = Tunes.repeating("keys", List.of(0, 15, 16), 0);
        assertEquals(16, Fade.volumes(15).entries().size());
        assertEquals(List.of("row 0: Timer A: a source on setR8 whose row 2 is 16, and a key is"
                + " 0 to 15"), Check.of(of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), keys, Tunes.mapping(Fade.volumes(15)))), Set.of(), Map.of()))));
        assertEquals(List.of(), Check.of(of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), keys, Tunes.NO_PARTS)), Set.of(), Map.of()))),
                "16 is a volume of setR8 through the identity");
    }

    /**
     * A remap through tables of 16 entries against the start on its
     * timer, at a row before it and at a row after it: value 1 through
     * {@code up}, entry k k + 16, maps above the 15 of R1, and value 2,
     * 16, is above the last key of {@code V10}. The lines come in row
     * order and within a row in value order, prefixed with the row of the
     * start (SPEC.md 1.12 item 2.4.2.4).
     */
    @Test
    void aKeyAboveTheLastKeyOfATableOf16EntriesIsAnErrorOfARemap() {
        Transformation up = transformation("up", key -> key + 16, 16);
        YMXS.Triple chord = new YMXS.Triple("chord", Tunes.repeating(List.of(
                new YMXS.Three(28, 1, 16), new YMXS.Three(28, 1, 12)), 0));
        Row start = new Row(Map.of(), Map.of(Timer.A, Fade.voice(chord, Tunes.NO_PARTS)), Set.of(), Map.of());
        Row remap = new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.mapping(Tunes.IDENTITY,
                up, Fade.volumes(10)))), Set.of(), Map.of());
        List<String> lines = List.of(
                "value 1 of row 0 maps to 17 on setVoiceA, and the target is 0 to 15",
                "a source on setVoiceA whose row 0 is 16, and a key is 0 to 15",
                "value 1 of row 1 maps to 17 on setVoiceA, and the target is 0 to 15");
        assertEquals(lines.stream().map(line -> "row 1: Timer A: start of row 0: " + line)
                .toList(), Check.of(of(start, remap)), "after the start");
        assertEquals(lines.stream().map(line -> "row 0: Timer A: start of row 1: " + line)
                .toList(), Check.of(of(remap, start)), "before the start");
    }

    /**
     * Two sources of equal rows under two names are two sources (SPEC.md
     * 1.9), so a remap reads its mapping against each, and the lines of
     * each are prefixed with the row of the first start that connects it
     * (SPEC.md 1.12 item 2.4.2.4). A connection is read once, at that
     * first start.
     */
    @Test
    void aRemapAgainstTwoSourcesOfEqualRowsPrefixesTheRowOfEachStart() {
        Single a = Tunes.repeating("a", List.of(16), 0);
        Single b = Tunes.repeating("b", List.of(16), 0);
        Row remap = new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.mapping(
                Fade.volumes(15)))), Set.of(), Map.of());
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8), a,
                        Tunes.NO_PARTS)), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8), b,
                        Tunes.NO_PARTS)), Set.of(), Map.of()),
                remap,
                new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8), a,
                        Tunes.NO_PARTS)), Set.of(), Map.of()));
        assertEquals(List.of(
                "row 2: Timer A: start of row 0: a source on setR8 whose row 0 is 16, and a key"
                        + " is 0 to 15",
                "row 2: Timer A: start of row 1: a source on setR8 whose row 0 is 16, and a key"
                        + " is 0 to 15"), Check.of(tune));
        assertEquals("tune 1: row 2: Timer A: start of row 0: a source on setR8 whose row 0"
                + " is 16, and a key is 0 to 15", Check.of(Tunes.multi(tune)).get(0),
                "the prefixes accumulate");
    }

    /** A start of {@code source} on {@code target} through the mapping of
     *  no parts, at 819 ticks a second and both resets set. */
    private static Start starting(YMXS.Target target, Source source) {
        return Tunes.starting(target, source, Prescaler.BY_50, 60, true, true, false,
                Tunes.NO_PARTS, Tunes.whole(source));
    }

    /** A tune of these operations, one map a row, at 50 Hz, repeating to row
     *  0. */
    private static Tune operations(List<Map<Timer, YMXS.Operation>> operations) {
        return of(operations.stream().map(one -> new Row(Map.of(), one, Set.of(), Map.of())).toArray(Row[]::new));
    }

    /** A tune of 12 rows with errors in remaps on Timers A, B and D: several
     *  targets and connections on each timer, a connection started at two
     *  rows, a remap before a later start, and equal mappings at several
     *  rows. */
    private static Tune remapped() {
        Single lo = Tunes.repeating("lo", List.of(3, 20), 0);
        Single hi = Tunes.repeating("hi", List.of(40, 5), 0);
        YMXS.Pair tone = new YMXS.Pair("tone", Tunes.repeating(List.of(new YMXS.Two(300, 16),
                new YMXS.Two(10, 2)), 0));
        YMXS.Triple note = new YMXS.Triple("note", Tunes.repeating(List.of(
                new YMXS.Three(1, 1, 12), new YMXS.Three(1, 1, 20)), 0));
        YMXS.Pair envelope = new YMXS.Pair("env", Tunes.repeating(List.of(
                new YMXS.Two(255, 0)), 0));
        Change up = Tunes.remap(Tunes.mapping(transformation("up", key -> key + 20, 16)));
        Change big = Tunes.remap(Tunes.mapping(transformation("big", key -> key, 256)));
        Change v15 = Tunes.remap(Tunes.mapping(Fade.volumes(15)));
        Change voice = Tunes.remap(Tunes.mapping(Tunes.IDENTITY, Tunes.IDENTITY,
                Fade.volumes(15)));
        OneTarget r8 = Tunes.setting(Register.R8);
        OneTarget r10 = Tunes.setting(Register.R10);
        Map<Timer, Map<Integer, YMXS.Operation>> plan = Map.of(
                Timer.A, Map.of(0, starting(r8, lo), 1, up,
                        2, starting(new YMXS.SetTone(YMXS.Voice.A), tone), 3, up, 5, up,
                        6, Tunes.remap(Tunes.mapping(Tunes.IDENTITY, Fade.volumes(15))), 8, up),
                Timer.B, Map.of(0, starting(new YMXS.SetVoice(YMXS.Voice.B), note),
                        4, voice, 7, starting(r8, hi), 8, big, 9, voice, 11, big),
                Timer.D, Map.of(0, starting(r10, lo), 1, starting(r8, lo),
                        2, Tunes.remap(Tunes.NO_PARTS), 3, up, 4, starting(r10, lo), 5, v15,
                        6, starting(new YMXS.SetEnvelope(), envelope), 7, up, 10, v15));
        List<Map<Timer, YMXS.Operation>> rows = new ArrayList<>();
        for (int at = 0; at < 12; at++) {
            rows.add(new EnumMap<>(Timer.class));
        }
        plan.forEach((timer, row) -> row.forEach((at, effect) -> rows.get(at).put(timer,
                effect)));
        return operations(rows);
    }

    /**
     * A remap is read against every start on its timer at any row: the part
     * counts once a target, then each connection once, under the row of its
     * first start, in source-row and value order (SPEC.md 1.12). A tune
     * check reads each mapping once a timer.
     */
    @Test
    void remapsOnThreeTimersReadEveryTargetAndConnectionOnTheirTimer() {
        String toneA = "a mapping of 1 parts on setToneA, which reads 2";
        String envelope = "a mapping of 1 parts on setEnvelope, which reads 2";
        String twenty = " whose row 1 is 20, and a key is 0 to 15";
        String a0 = "Timer A: start of row 0: a source on setR8" + twenty;
        String d0 = "Timer D: start of row 0: a source on setR10" + twenty;
        String d1 = "Timer D: start of row 1: a source on setR8" + twenty;
        String b0 = "Timer B: start of row 0: a source on setVoiceB" + twenty;
        String b7 = "Timer B: start of row 7: value 0 of row 0 maps to 40 on setR8, and the"
                + " target is 0 to 31";
        assertEquals(List.of(
                "row 1: Timer A: " + toneA,
                "row 1: " + a0,
                "row 2: Timer A: a source on setToneA whose row 0 is 300, and the target is 0"
                        + " to 255",
                "row 2: Timer A: a source on setToneA whose row 0 is 16, and the target is 0"
                        + " to 15",
                "row 3: Timer A: " + toneA,
                "row 3: " + a0,
                "row 3: Timer D: " + envelope,
                "row 3: " + d0,
                "row 3: " + d1,
                "row 4: Timer B: a mapping of 3 parts on setR8, which reads 1",
                "row 4: " + b0,
                "row 5: Timer A: " + toneA,
                "row 5: " + a0,
                "row 5: Timer D: " + envelope,
                "row 5: " + d0,
                "row 5: " + d1,
                "row 6: Timer A: a mapping of 2 parts on setR8, which reads 1",
                "row 6: Timer A: start of row 2: value 0 of row 0 maps to 300 on setToneA, and"
                        + " the target is 0 to 255",
                "row 6: Timer A: start of row 2: a source on setToneA whose row 0 is 16, and a"
                        + " key is 0 to 15",
                "row 7: Timer B: a source on setR8 whose row 0 is 40, and the target is 0 to"
                        + " 31",
                "row 7: Timer D: " + envelope,
                "row 7: " + d0,
                "row 7: " + d1,
                "row 8: Timer A: " + toneA,
                "row 8: " + a0,
                "row 8: Timer B: a mapping of 1 parts on setVoiceB, which reads 3",
                "row 8: " + b7,
                "row 9: Timer B: a mapping of 3 parts on setR8, which reads 1",
                "row 9: " + b0,
                "row 10: Timer D: " + envelope,
                "row 10: " + d0,
                "row 10: " + d1,
                "row 11: Timer B: a mapping of 1 parts on setVoiceB, which reads 3",
                "row 11: " + b7), Check.of(remapped()));
    }

    /** A note of {@code rows} rows on a voice: tone fine {@code step} a row
     *  modulo 256, then tone coarse and volume the row modulo 16. */
    private static YMXS.Triple note(String name, int rows, int step) {
        List<YMXS.Three> values = new ArrayList<>();
        for (int at = 0; at < rows; at++) {
            values.add(new YMXS.Three(at * step % 256, at % 16, at % 16));
        }
        return new YMXS.Triple(name, Tunes.repeating(values, 0));
    }

    /** A tune of 16,384 rows, 128 patterns of 128 rows. Timers A, B and D
     *  start a source every 8 rows, A and B on a voice and D on R10, and
     *  each remaps it three times in each 8 rows through one of four
     *  transformations, 18,432 remaps. The tune has no fault. */
    private static Tune song() {
        YMXS.Triple lead = note("lead", 512, 3);
        List<List<YMXS.Triple>> voices = List.of(List.of(lead, note("pad", 384, 5)),
                List.of(note("bass", 640, 7), lead));
        List<Integer> levels = new ArrayList<>();
        for (int at = 0; at < 256; at++) {
            levels.add(at % 16);
        }
        Single drum = Tunes.repeating("drum", levels, 0);
        List<Transformation> volumes = List.of(Fade.volumes(15), Fade.volumes(11),
                Fade.volumes(7), Fade.volumes(3));
        List<Map<Timer, YMXS.Operation>> rows = new ArrayList<>();
        for (int at = 0; at < 16384; at++) {
            rows.add(new EnumMap<>(Timer.class));
        }
        for (int block = 0; block < rows.size() / 8; block++) {
            Map<Timer, YMXS.Operation> starts = rows.get(block * 8);
            starts.put(Timer.A, starting(new YMXS.SetVoice(YMXS.Voice.A),
                    voices.get(0).get(block % 2)));
            starts.put(Timer.B, starting(new YMXS.SetVoice(YMXS.Voice.B),
                    voices.get(1).get(block % 2)));
            starts.put(Timer.D, starting(Tunes.setting(Register.R10), drum));
            for (int k = 0; k < 3; k++) {
                Transformation volume = volumes.get((block * 3 + k) % volumes.size());
                Map<Timer, YMXS.Operation> remaps = rows.get(block * 8 + 2 + 2 * k);
                Change voice = Tunes.remap(Tunes.mapping(Tunes.IDENTITY, Tunes.IDENTITY,
                        volume));
                remaps.put(Timer.A, voice);
                remaps.put(Timer.B, voice);
                remaps.put(Timer.D, Tunes.remap(Tunes.mapping(volume)));
            }
        }
        return operations(rows);
    }

    /**
     * A tune check reads the rows of the tune for starts once a timer with
     * a remap, and each start on it once. It reads each mapping of the
     * remaps on a timer once against the connections of the timer: four
     * mappings, each over lead and pad on Timer A, 896 rows, over bass and
     * lead on Timer B, 1,152 rows, and over drum on Timer D, 256 rows. A
     * check that read the starts at every remap would read 18,432 × 2,048
     * starts and 6,144 × 2,304 source rows.
     */
    @Test
    void aTuneCheckReadsEachStartOnceAndEachMappingOnceATimer() {
        Check.Work work = new Check.Work();
        assertEquals(List.of(), Check.of(song(), work), "the song reads clean");
        assertEquals(List.of(3 * 16384, 6144, 4 * (896 + 1152 + 256)),
                List.of(work.rows, work.starts, work.sources),
                "the rows, the starts and the source rows read");
    }

    /** A tune of 4,096 starts on Timer A of 64-row sources on R8, all named
     *  s and each of other rows, and a remap after every 64th start where
     *  {@code remaps} is set. */
    private static Tune distinct(boolean remaps) {
        List<Map<Timer, YMXS.Operation>> rows = new ArrayList<>();
        for (int i = 0; i < 4096; i++) {
            List<Integer> values = new ArrayList<>(java.util.Collections.nCopies(61, 0));
            values.addAll(List.of(i / 256 % 16, i / 16 % 16, i % 16));
            rows.add(new EnumMap<>(Map.of(Timer.A, starting(Tunes.setting(Register.R8),
                    Tunes.repeating("s", values, 0)))));
            rows.add(new EnumMap<>(Timer.class));
            if (remaps && i % 64 == 0) {
                rows.getLast().put(Timer.A, Tunes.remap(Tunes.NO_PARTS));
            }
        }
        return operations(rows);
    }

    /** Without a remap a tune check leaves the starts on a timer unread.
     *  With one, it reads each of 4,096 starts once, and the mapping of no
     *  parts once over the 4,096 connections. */
    @Test
    void distinctSourcesOfOneNameAndRowCountAreReadOnce() {
        Check.Work work = new Check.Work();
        Check.of(distinct(false), work);
        assertEquals(List.of(0, 0, 0), List.of(work.rows, work.starts, work.sources),
                "a tune without a remap");
        work = new Check.Work();
        assertEquals(List.of(), Check.of(distinct(true), work), "the tune reads clean");
        assertEquals(List.of(8192, 4096, 4096 * 64),
                List.of(work.rows, work.starts, work.sources),
                "the rows, the starts and the source rows read");
    }

    /**
     * A transformation of 0 entries and one of 257 have the line of their
     * count under their number, and a value through either has no key
     * line, through a start or a remap (SPEC.md 1.11, 1.12 item 2.3); 300
     * is above 256, the entries of the second less one.
     */
    @Test
    void aTransformationOf0Or257EntriesHasTheLineOfItsCountAlone() {
        Single keys = Tunes.repeating("keys", List.of(0, 300), 0);
        for (int entries : List.of(0, 257)) {
            Transformation odd = transformation("odd", key -> key % 256, entries);
            Tune tune = of(new Row(Map.of(), Map.of(Timer.A,
                            mapped(Tunes.setting(Register.R8), keys, Tunes.mapping(odd))), Set.of(), Map.of()),
                    new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.mapping(odd))), Set.of(), Map.of()));
            assertEquals(List.of("transformation 1, odd: the transformation has " + entries
                    + " entries, and a transformation has 1 to 256"), Check.of(tune));
            assertEquals(List.of("the transformation has " + entries + " entries, and a"
                    + " transformation has 1 to 256"), Check.of(odd));
        }
        assertEquals(List.of(), Check.of(transformation("", key -> key, 255)),
                "255 entries is a transformation");
        assertEquals(List.of(), Check.of(transformation("", key -> key, 200)),
                "and 200 is one too");
    }

    /**
     * A name with a line feed or a carriage return in it is in a line with
     * each as the two characters {@code \n} or {@code \r}, so the line is
     * one line: in the prefix of a transformation, and in the line of a
     * source and of a transformation a form declares and no row uses
     * (SPEC.md 1.12, json.md 8.1, csv.md 5.1).
     */
    @Test
    void aNameWithALineFeedOrACarriageReturnIsOneLine() {
        assertEquals("a\\nb\\rc\\n", Check.named("a\nb\rc\n"));
        assertEquals("a \"b\" \\ c", Check.named("a \"b\" \\ c"),
                "a quotation mark and a backslash are as they are");
        for (String[] one : new String[][] {{"a\nb", "a\\nb"}, {"a\rb", "a\\rb"}}) {
            Transformation odd = new Transformation(one[0], List.of());
            assertEquals(List.of("transformation 1, " + one[1] + ": the transformation has 0"
                    + " entries, and a transformation has 1 to 256"),
                    Check.of(of(new Row(Map.of(), Map.of(Timer.A,
                            mapped(Tunes.setting(Register.R8), SQUARE, Tunes.mapping(odd))), Set.of(), Map.of()))));
            assertEquals(List.of("source 2, " + one[1] + ", is started by no row, and a"
                    + " source a tune does not run is dropped where this form is read",
                    "transformation 1, " + one[1] + ", is used by no row, and a transformation"
                    + " a tune does not map through is dropped where this form is read"),
                    Check.declared(List.of(SQUARE, Tunes.repeating(one[0], List.of(1), 0)),
                            List.of(new Transformation(one[0], List.of(0))),
                            of(starts(SQUARE, true))));
        }
    }

    /** A table of one entry has the key 0 alone: a value of 1 is above its
     *  last key, and the entry 40 of key 0 is above the 31 of R8. A start
     *  reports the key line in the pass before the line of the value
     *  mapped (SPEC.md 1.12 item 2.4.2.3). */
    @Test
    void aTableOfOneEntryHasTheKey0Alone() {
        Transformation one = new Transformation("one", List.of(40));
        assertEquals(List.of(), Check.of(one));
        assertEquals(40, Tunes.written(one, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> Tunes.written(one, 1));
        assertEquals(List.of(
                "row 0: Timer A: a source on setR8 whose row 1 is 1, and a key is 0 to 0",
                "row 0: Timer A: value 0 of row 0 maps to 40 on setR8, and the target is 0 to"
                        + " 31"), Check.of(of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), Tunes.repeating("keys", List.of(0, 1), 0),
                        Tunes.mapping(one))), Set.of(), Map.of()))));
    }

    /**
     * A table of 16 entries whose entry 1 is 300 has the line of that
     * entry under its number, and a value through it is still read: key 0
     * reaches the entry 40, above the 31 of R8, key 1 reaches the entry
     * outside 0 to 255 and is skipped, and 20 is above the last key, 15.
     * A start and a remap read it alike (SPEC.md 1.12).
     */
    @Test
    void aTableOfOneEntryOutsideAByteReadsTheEntriesOfTheOtherKeys() {
        Transformation bad = new Transformation("v", new ArrayList<>(
                transformation("", key -> key - 2, 16).entries()));
        bad.entries().set(0, 40);
        bad.entries().set(1, 300);
        Single keys = Tunes.repeating("s", List.of(0, 1, 20), 0);
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8),
                        keys, Tunes.mapping(bad))), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.mapping(bad))), Set.of(), Map.of()));
        assertEquals(List.of(
                "transformation 1, v: entry 1 is 300, and an entry is 0 to 255",
                "row 0: Timer A: a source on setR8 whose row 2 is 20, and a key is 0 to 15",
                "row 0: Timer A: value 0 of row 0 maps to 40 on setR8, and the target is 0 to"
                        + " 31",
                "row 1: Timer A: start of row 0: value 0 of row 0 maps to 40 on setR8, and the"
                        + " target is 0 to 31",
                "row 1: Timer A: start of row 0: a source on setR8 whose row 2 is 20, and a key"
                        + " is 0 to 15"), Check.of(tune));
    }

    /** A table of 16 entries and one of 256 under one name, the first 16
     *  entries of the two equal, are two transformations of the tune
     *  (SPEC.md 3.6.2). */
    @Test
    void aTableOf16EntriesAndOneOf256OfOneNameAreTwoTransformations() {
        Transformation short16 = transformation("V15", key -> key, 16);
        Transformation long256 = transformation("V15", key -> key, 256);
        assertEquals(short16.entries(), long256.entries().subList(0, 16));
        assertTrue(!short16.equals(long256), "the entries differ in number");
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A,
                        mapped(Tunes.setting(Register.R8), SQUARE, Tunes.mapping(short16))), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.mapping(long256))), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.mapping(short16))), Set.of(), Map.of()));
        assertEquals(List.of(short16, long256), Tunes.transformations(tune));
        assertEquals(1, Tunes.number(Tunes.transformations(tune), short16));
        assertEquals(2, Tunes.number(Tunes.transformations(tune), long256));
        assertEquals(List.of(), Check.of(tune));
    }

    /**
     * Checks report order (SPEC.md 1.12): transformation errors before
     * row errors; source and key checks before mapped-value checks at a
     * start; part counts per target before value checks per connection
     * at a remap. Remap errors include the start-row prefix. The
     * invalid entry count of {@code broken} suppresses dependent key
     * checks.
     */
    @Test
    void theErrorsOfTransformationsAndMappingsComeInTheOrderOfOneTwelve() {
        Transformation broken = new Transformation("broken", new ArrayList<>(
                transformation("", key -> key % 256, 257).entries()));
        broken.entries().set(3, 300);
        broken.entries().set(7, -1);
        Transformation same = transformation("same", key -> key, 256);
        Transformation sixteen = transformation("sixteen", key -> key, 16);
        Single loud = Tunes.repeating("loud", List.of(5, 300), 0);
        Single under = Tunes.repeating("under", List.of(-3), 0);
        Single high = Tunes.repeating("high", List.of(40, 2), 0);
        YMXS.Triple chord = new YMXS.Triple("chord", Tunes.repeating(List.of(
                new YMXS.Three(300, 1, 40), new YMXS.Three(10, 20, 20)), 0));
        YMXS.Mapping two = Tunes.mapping(Tunes.IDENTITY, Tunes.IDENTITY);
        Tune tune = new Tune("", "", "", 0, Tunes.repeating(List.of(
                new Row(Map.of(Register.R8, 99), Map.of(
                        Timer.A, Tunes.start(
                                new YMXS.ThreeConnection(new YMXS.SetVoice(YMXS.Voice.A), chord),
                                Tunes.retune(Prescaler.BY_200, 400, true, true), false,
                                Tunes.mapping(Tunes.IDENTITY, same, same)),
                        Timer.B, mapped(Tunes.setting(Register.R8), loud,
                                Tunes.mapping(broken)),
                        Timer.C, mapped(Tunes.setting(Register.R9), under, two)), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(two),
                        Timer.D, Tunes.remap(Tunes.NO_PARTS)), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.A,
                        mapped(Tunes.setting(Register.R10), high, Tunes.NO_PARTS),
                        Timer.B, mapped(Tunes.setting(Register.R9),
                                Tunes.repeating("keys", List.of(16), 0),
                                Tunes.mapping(sixteen))), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.mapping(Tunes.IDENTITY,
                        Tunes.IDENTITY, sixteen))), Set.of(), Map.of())), 0));
        assertEquals(List.of(same, broken, sixteen), Tunes.transformations(tune),
                "Timer A maps through same before Timer B through broken, and sixteen"
                        + " comes at row 2");
        assertEquals(List.of(
                "a rate of 0: a player is called at least once a second",
                "transformation 2, broken: the transformation has 257 entries, and a"
                        + " transformation has 1 to 256",
                "transformation 2, broken: entry 3 is 300, and an entry is 0 to 255",
                "transformation 2, broken: entry 7 is -1, and an entry is 0 to 255",
                "row 0: R8 is 0 to 31, and this row sets it to 99",
                "row 0: Timer A: a count of 400: a timer's data register is a byte, 0 to 255,"
                        + " and 0 counts 256",
                "row 0: Timer A: a source on setVoiceA whose row 0 is 300, and the target is 0"
                        + " to 255",
                "row 0: Timer A: value 2 of row 0 maps to 40 on setVoiceA, and the target is 0"
                        + " to 31",
                "row 0: Timer A: value 1 of row 1 maps to 20 on setVoiceA, and the target is 0"
                        + " to 15",
                "row 0: Timer C: row 0 is -3, and a register is 0 upward",
                "row 0: Timer C: a mapping of 2 parts on setR9, which reads 1",
                "row 1: Timer A: a mapping of 2 parts on setVoiceA, which reads 3",
                "row 1: Timer A: a mapping of 2 parts on setR10, which reads 1",
                "row 2: Timer A: a source on setR10 whose row 0 is 40, and the target is 0 to"
                        + " 31",
                "row 2: Timer B: a source on setR9 whose row 0 is 16, and a key is 0 to 15",
                "row 3: Timer A: a mapping of 3 parts on setR10, which reads 1",
                "row 3: Timer A: start of row 0: value 0 of row 0 maps to 300 on setVoiceA,"
                        + " and the target is 0 to 255",
                "row 3: Timer A: start of row 0: a source on setVoiceA whose row 0 is 40, and a"
                        + " key is 0 to 15",
                "row 3: Timer A: start of row 0: value 1 of row 1 maps to 20 on setVoiceA, and"
                        + " the target is 0 to 15",
                "row 3: Timer A: start of row 0: a source on setVoiceA whose row 1 is 20, and a"
                        + " key is 0 to 15"),
                Check.of(tune));
    }

    /** The fade of SPEC.md 3.6.5 and the start that maps the volume of
     *  setVoiceA alone keep every condition and every rule. */
    @Test
    void aFadeKeepsEveryConditionAndEveryRule() {
        for (Tune tune : List.of(Fade.tune(), Fade.wide())) {
            assertEquals(List.of(), Check.of(tune), tune.title());
            assertEquals(List.of(), Check.writing(tune), tune.title());
        }
    }

    /** A remap of SQUARE on setR8 through the identity, a row of the
     *  remap on Timer A. */
    private static Row remaps() {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.NO_PARTS)), Set.of(), Map.of());
    }

    /** A remap leaves the run of the effect as it was: the rows that set
     *  its register before it and after it are one line (SPEC.md 6.3
     *  step 2(d)). */
    @Test
    void aRemapLeavesTheRunAsItWas() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("rows 1 to 3: Timer A runs on R8 from row 0, and 2 of them set"
                + " it"), Check.writing(of(starts(SQUARE, true), sets, remaps(), sets)));
    }

    @Test
    void aRemapLeavesTheStartPending() {
        Tune tune = of(slow(Register.R8, SQUARE, false), deferring(Register.R9, DRUM),
                remaps(), Tunes.row(Map.of(Register.R9, 12)), Tunes.EMPTY);
        assertEquals(List.of("row 3: Timer A runs on R9, and this row sets it" + RECKONED),
                Check.writing(tune), "the remap is of the square, which still runs");
    }

    /** Rule 1(d): a change of the mapping, of the cut or of a reset alone
     *  at the repeat row leaves the effect running from the pass before, so
     *  its line is reported, where a change with a prescaler or a count
     *  there writes the timer (SPEC.md 6.3 step 5). */
    @Test
    void aRemapAtTheRepeatRowLeavesTheWrapToTheRule() {
        String wraps = "the tune repeats to row 1, and Timer A runs on R8 when its last row"
                + " has played: the wrap resumes with the timer running from the pass before";
        assertEquals(List.of(wraps), Check.writing(new Tune("", "", "", 50,
                Tunes.repeating(List.of(starts(SQUARE, true), remaps()), 1))));
        Change place = new Change(Optional.empty(), OptionalInt.empty(), Optional.empty(),
                Optional.empty(), false, true);
        assertEquals(List.of(wraps), Check.writing(new Tune("", "", "", 50,
                Tunes.repeating(List.of(starts(SQUARE, true), new Row(Map.of(),
                        Map.of(Timer.A, place), Set.of(), Map.of())), 1))),
                "a change of the place's reset alone");
        Change timer = new Change(Optional.empty(), OptionalInt.empty(), Optional.empty(),
                Optional.empty(), true, false);
        assertEquals(List.of(), Check.writing(new Tune("", "", "", 50,
                Tunes.repeating(List.of(starts(SQUARE, true), new Row(Map.of(),
                        Map.of(Timer.A, timer), Set.of(), Map.of())), 1))),
                "a change of the timer's reset alone restarts the timer");
        assertEquals(List.of(), Check.writing(new Tune("", "", "", 50,
                Tunes.repeating(List.of(starts(SQUARE, true), new Row(Map.of(),
                        Map.of(Timer.A, Tunes.bend(Prescaler.BY_4, 90)), Set.of(), Map.of())), 1))));
        Change prescaler = new Change(Optional.of(Prescaler.BY_10), OptionalInt.empty(),
                Optional.empty(), Optional.empty(), false, false);
        assertEquals(List.of(), Check.writing(new Tune("", "", "", 50,
                Tunes.repeating(List.of(starts(SQUARE, true), new Row(Map.of(),
                        Map.of(Timer.A, prescaler), Set.of(), Map.of())), 1))),
                "a change of the prescaler alone");
    }

    /** An effect runs on every register its target writes, its mapping
     *  changing the values written alone (SPEC.md 6.2(b)): a start that
     *  maps the volume of setVoiceA runs on R8 for rules 1 and 2. */
    @Test
    void anEffectThroughAMappingRunsOnTheRegistersOfItsTarget() {
        Tune one = of(new Row(Map.of(), Map.of(Timer.A, Fade.voice(Fade.NOTE, Fade.volume(5))), Set.of(), Map.of()),
                Tunes.row(Map.of(Register.R8, 12)));
        List<String> said = Check.writing(one);
        assertEquals(1, said.size(), said.toString());
        assertTrue(said.get(0).startsWith("row 1: Timer A runs on R")
                && said.get(0).endsWith(", and this row sets it"), said.get(0));
        Tune two = of(new Row(Map.of(), Map.of(Timer.A, Fade.voice(Fade.NOTE, Fade.volume(5))), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.B, mapped(Tunes.setting(Register.R8), SQUARE,
                        Tunes.mapping(Fade.volumes(10)))), Set.of(), Map.of()),
                new Row(Map.of(), Map.of(Timer.B, Tunes.STOP), Set.of(), Map.of()));
        assertEquals(List.of("row 1: Timer B starts on R8, where Timer A runs: rule 2 leaves"
                + " the order of two timers writing one register to the writer"),
                Check.writing(two));
    }

    // ------------------------------------ the values a timer keeps, SPEC.md 1.7

    /** A change of these fields and resets. */
    private static Change change(Optional<Prescaler> prescaler, OptionalInt count,
                                 Optional<Mapping> mapping, Optional<Cut> cut,
                                 boolean timerReset, boolean placeReset) {
        return new Change(prescaler, count, mapping, cut, timerReset, placeReset);
    }

    /** A change of no field, with these resets. */
    private static Change resets(boolean timerReset, boolean placeReset) {
        return change(Optional.empty(), OptionalInt.empty(), Optional.empty(),
                Optional.empty(), timerReset, placeReset);
    }

    /** A start of {@code source} on setR8 on Timer A with the fields of
     *  {@code change}. */
    private static Row bare(Single source, Change change) {
        return new Row(Map.of(), Map.of(Timer.A, new Start(new OneConnection(
                Tunes.setting(Register.R8), source), false, change)), Set.of(), Map.of());
    }

    /** A row of {@code operation} on Timer A. */
    private static Row on(YMXS.Operation operation) {
        return new Row(Map.of(), Map.of(Timer.A, operation), Set.of(), Map.of());
    }

    /**
     * A start without a prescaler or a count has the one its timer keeps
     * after its row, and where the timer keeps none it is an error: the
     * prescaler line, then the count line, then the count of the start
     * where it has one. A check reads the values a timer keeps in row
     * order from row 0, so a change after the start is too late (SPEC.md
     * 1.11, 1.12 item 2.4.2.1).
     */
    @Test
    void aStartOfNoPrescalerOrNoCountWhereTheTimerKeepsNoneIsAnError() {
        String prescaler = "row 0: Timer A: a start of no prescaler, and this timer keeps none";
        String count = "row 0: Timer A: a start of no count, and this timer keeps none";
        assertEquals(List.of(prescaler, count), Check.of(of(bare(SQUARE, resets(true, true)))));
        assertEquals(List.of(prescaler, "row 0: Timer A: a count of 400: a timer's data"
                + " register is a byte, 0 to 255, and 0 counts 256"),
                Check.of(of(bare(SQUARE, change(Optional.empty(), OptionalInt.of(400),
                        Optional.empty(), Optional.empty(), true, true)))),
                "the count of the start follows the line of the prescaler");
        assertEquals(List.of(count), Check.of(of(bare(SQUARE, change(
                Optional.of(Prescaler.BY_4), OptionalInt.empty(), Optional.empty(),
                Optional.empty(), true, true)))));
        assertEquals(List.of(), Check.of(of(on(Tunes.bend(Prescaler.BY_4, 100)),
                bare(SQUARE, resets(true, true)))), "a change before the start");
        assertEquals(List.of(prescaler, count), Check.of(of(bare(SQUARE, resets(true, true)),
                on(Tunes.bend(Prescaler.BY_4, 100)))), "a change after the start");
        assertEquals(List.of(), Check.of(of(starts(SQUARE, true), on(Tunes.STOP),
                bare(OTHER, resets(true, true)))),
                "a stop leaves the values the timer keeps");
    }

    /** A change sets one field at least or one reset: one of no field and
     *  no reset is an error, and one of a reset alone restarts the source
     *  (SPEC.md 1.11). */
    @Test
    void aChangeOfNoFieldAndNoResetIsAnError() {
        assertEquals(List.of("row 1: Timer A: a change of no field and no reset: a change sets"
                + " one at least"), Check.of(of(starts(SQUARE, true), on(resets(false, false)))));
        assertEquals(List.of(), Check.of(of(starts(SQUARE, true), on(resets(false, true)))));
        assertEquals(List.of(), Check.of(of(starts(SQUARE, true), on(resets(true, false)))));
    }

    /**
     * The rate of a change with a prescaler or a count is that of the
     * prescaler and the count its timer keeps after its row: a change of the
     * count alone to 1 at a prescaler of 4 comes to 614,400 ticks a second.
     * A later change of the mapping alone leaves the rate as it was and
     * reports no rate line. A count outside 0 to 255 is the line of the
     * count alone (SPEC.md 1.11, 1.12 item 2.4.2).
     */
    @Test
    void theRateOfAChangeIsTheRateItsTimerKeeps() {
        String rate = "Timer A: a rate of 614400 ticks a second: a 68000 at 8 MHz enters an"
                + " interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it"
                + " has";
        Change count = change(Optional.empty(), OptionalInt.of(1), Optional.empty(),
                Optional.empty(), false, false);
        assertEquals(List.of("row 1: " + rate),
                Check.of(of(starts(SQUARE, true), on(count), remaps())),
                "a change of the count alone, then a change of the mapping alone");
        assertEquals(List.of("row 1: Timer A: a count of 300: a timer's data register is a"
                + " byte, 0 to 255, and 0 counts 256"),
                Check.of(of(starts(SQUARE, true), on(Tunes.bend(Prescaler.BY_4, 300)))));
        assertEquals(List.of("row 1: " + rate), Check.of(of(on(count), bare(SQUARE,
                change(Optional.of(Prescaler.BY_4), OptionalInt.empty(), Optional.empty(),
                        Optional.empty(), true, true)))), "the rate of a start");
    }

    /**
     * The mapping of a start without one is the mapping its timer keeps
     * after its row: a change of the mapping through V15 on an idle timer,
     * then a start of a source whose row 0 is 16, reports the key at the
     * start and at the change, read against the start (SPEC.md 1.11).
     */
    @Test
    void theMappingOfAStartWithoutOneIsTheMappingItsTimerKeeps() {
        Single keys = Tunes.repeating("keys", List.of(16), 0);
        String key = "a source on setR8 whose row 0 is 16, and a key is 0 to 15";
        Tune tune = of(on(Tunes.remap(Tunes.mapping(Fade.volumes(15)))),
                bare(keys, Tunes.retune(Prescaler.BY_4, 100, true, true)));
        assertEquals(List.of("row 0: Timer A: start of row 1: " + key, "row 1: Timer A: " + key),
                Check.of(tune));
        assertEquals(List.of("row 0: Timer A: start of row 2: " + key),
                Check.of(of(on(Tunes.remap(Tunes.mapping(Fade.volumes(15)))),
                        on(Tunes.remap(Tunes.NO_PARTS)), bare(keys,
                                Tunes.retune(Prescaler.BY_4, 100, true, true)))),
                "the start reads 16 through the identity of the change before it, and the"
                        + " first change is read against the start");
    }

    /** The reckoning of a start reads the prescaler and the count its timer
     *  keeps after its row: the drum of four rows at 200 x 200 runs four
     *  frames of a 50 Hz tune where the start has neither (SPEC.md 6.4). */
    @Test
    void theReckoningReadsTheRateTheTimerKeeps() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("rows 2 to 3: Timer A runs on R8 from row 1, and 2 of them set it"
                + RECKONED), Check.writing(of(on(Tunes.bend(Prescaler.BY_200, 200)),
                bare(DRUM, resets(true, true)), sets, sets, Tunes.EMPTY, Tunes.EMPTY,
                sets)));
    }

    // ----------------------------------------------------- cuts, SPEC.md 3.7

    /** A start on Timer A of {@code source} on setR8 under {@code cut}, at
     *  {@code prescaler} and {@code count}, both resets set. */
    private static Row cut(Single source, Cut cut, Prescaler prescaler, int count) {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.starting(Tunes.setting(Register.R8),
                source, prescaler, count, true, true, false, Tunes.NO_PARTS, cut)), Set.of(),
                Map.of());
    }

    /** A recut of Timer A to rows {@code first} to {@code last}. */
    private static Row recuts(int first, int last) {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.recut(new Cut(first, last))), Set.of(), Map.of());
    }

    /** The first row and the last row of a cut are rows of the source of its
     *  start, the last at or above the first: each outside is a line, after
     *  the lines of the source and its mapping (SPEC.md 1.11, 1.12). */
    @Test
    void aCutOutsideItsSourceIsAnErrorOfAStart() {
        assertEquals(List.of(), Check.of(of(cut(LONGER, new Cut(1, 2), Prescaler.BY_4, 100))),
                "a cut of the rows of the source");
        assertEquals(List.of(
                "row 0: Timer A: the source has 2 rows and the cut begins at row 2",
                "row 0: Timer A: the source has 2 rows and the cut ends at row 5"),
                Check.of(of(cut(SQUARE, new Cut(2, 5), Prescaler.BY_4, 100))));
        assertEquals(List.of(
                "row 0: Timer A: the source has 2 rows and the cut begins at row -1"),
                Check.of(of(cut(SQUARE, new Cut(-1, 1), Prescaler.BY_4, 100))));
        assertEquals(List.of(
                "row 0: Timer A: a cut of rows 1 to 0: a cut ends at or after the row it"
                        + " begins at"),
                Check.of(of(cut(SQUARE, new Cut(1, 0), Prescaler.BY_4, 100))));
        Single loud = Tunes.repeating("loud", List.of(40, 0), 0);
        assertEquals(List.of(
                "row 0: Timer A: a source on setR8 whose row 0 is 40, and the target is 0 to 31",
                "row 0: Timer A: the source has 2 rows and the cut ends at row 2"),
                Check.of(of(cut(loud, new Cut(0, 2), Prescaler.BY_4, 100))),
                "the lines of the cut follow those of the source");
    }

    /** A source of no rows is the error of its table alone: the cut of its
     *  whole table, rows 0 to -1, rests on that (SPEC.md 1.12). */
    @Test
    void aCutOfASourceOfNoRowsIsLeftToTheErrorOfItsTable() {
        Single none = Tunes.once("none", List.of());
        assertEquals(new Cut(0, -1), Tunes.whole(none));
        assertEquals(List.of("row 0: Timer A: the source has no rows: a clock reads one"),
                Check.of(of(cut(none, Tunes.whole(none), Prescaler.BY_4, 100))));
    }

    /** A recut is read against the source of each start on its timer, at
     *  any row, each source once in first-start order with the row of its
     *  first start; a last row below the first is one line, before them
     *  (SPEC.md 1.11, 1.12). */
    @Test
    void aRecutIsReadAgainstTheSourceOfEachStartOnItsTimer() {
        Row square = cut(SQUARE, new Cut(0, 1), Prescaler.BY_4, 100);
        Row longer = cut(LONGER, new Cut(0, 2), Prescaler.BY_4, 100);
        Row drum = cut(DRUM, new Cut(0, 3), Prescaler.BY_4, 100);
        assertEquals(List.of("row 2: Timer A: start of row 0: the source has 2 rows and the"
                + " cut ends at row 2"),
                Check.of(of(square, longer, recuts(1, 2), drum, square)),
                "the drum of four rows, started after the recut, has row 2");
        assertEquals(List.of(
                "row 1: Timer A: a cut of rows 3 to 2: a cut ends at or after the row it"
                        + " begins at",
                "row 1: Timer A: start of row 0: the source has 2 rows and the cut begins at"
                        + " row 3",
                "row 1: Timer A: start of row 0: the source has 2 rows and the cut ends at"
                        + " row 2",
                "row 1: Timer A: start of row 2: the source has 3 rows and the cut begins at"
                        + " row 3"),
                Check.of(of(square, recuts(3, 2), longer)));
        assertEquals(List.of(), Check.of(of(recuts(4, 5))),
                "a timer that starts no source has none to read the cut against");
    }

    /** A recut leaves the run of the effect and a pending start as they
     *  were (SPEC.md 6.3 step 2(d)). */
    @Test
    void aRecutLeavesTheRunAndThePendingStartAsTheyWere() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("rows 1 to 3: Timer A runs on R8 from row 0, and 2 of them set"
                + " it"), Check.writing(of(starts(SQUARE, true), sets, recuts(0, 0), sets)));
        Tune tune = of(slow(Register.R8, SQUARE, false), deferring(Register.R9, DRUM),
                recuts(1, 1), Tunes.row(Map.of(Register.R9, 12)), Tunes.EMPTY);
        assertEquals(List.of("row 3: Timer A runs on R9, and this row sets it" + RECKONED),
                Check.writing(tune), "the recut is of the square, which still runs");
    }

    /** Rule 1(d): a recut at the repeat row leaves the effect running from
     *  the pass before (SPEC.md 6.3 step 5). */
    @Test
    void aRecutAtTheRepeatRowLeavesTheWrapToTheRule() {
        assertEquals(List.of("the tune repeats to row 1, and Timer A runs on R8 when its"
                + " last row has played: the wrap resumes with the timer running from the"
                + " pass before"),
                Check.writing(new Tune("", "", "", 50,
                        Tunes.repeating(List.of(starts(SQUARE, true), recuts(1, 1)), 1))));
    }

    /** The reckoning of a source that plays once reads the rows of the cut
     *  of its start: the drum of four rows at 200 x 200 runs four frames of
     *  a 50 Hz tune, and two under the cut of rows 0 to 1. A recut leaves
     *  the reckoning as it was (SPEC.md 6.4). */
    @Test
    void theReckoningReadsTheRowsOfTheCutOfTheStart() {
        assertEquals(2, Chip.frames(Tunes.size(new Cut(0, 1)), Prescaler.BY_200, 200, 50));
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("row 1: Timer A runs on R8, and this row sets it" + RECKONED),
                Check.writing(of(cut(DRUM, new Cut(0, 1), Prescaler.BY_200, 200), sets, sets)),
                "the cut has run out by row 2");
        assertEquals(List.of("rows 1 to 3: Timer A runs on R8 from row 0, and 2 of them set it"
                + RECKONED), Check.writing(of(cut(DRUM, Tunes.whole(DRUM), Prescaler.BY_200,
                200), sets, recuts(0, 1), sets)), "the recut leaves four frames");
    }

    // ------------------------------------------ copy from frame, SPEC.md 3.8

    /** A start on Timer A of copy from frame on {@code target} through
     *  {@code mapping} under {@code cut}, at 4 and 100, both resets set. */
    private static Row copies(Target target, Mapping mapping, Cut cut) {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.copying(target, Prescaler.BY_4, 100,
                true, true, false, mapping, cut)), Set.of(), Map.of());
    }

    /** Copy from frame on setR8 through the identity, under rows 0 to 0. */
    private static final Row COPIES = copies(Tunes.setting(Register.R8), Tunes.NO_PARTS,
            new Cut(0, 0));

    /** Copy from frame is a source of one row that repeats to row 0,
     *  outside the sources of the tune, and a form writes it as source 0
     *  (SPEC.md 1.9, 3.8.2, 7.4). */
    @Test
    void copyFromFrameIsOutsideTheSourcesOfTheTune() {
        Tune tune = of(Tunes.row(Map.of(Register.R8, 12)), COPIES, starts(SQUARE, true));
        assertEquals(List.of(SQUARE), Tunes.sources(tune));
        CopyFromFrame copy = new CopyFromFrame(Tunes.setting(Register.R8));
        assertEquals(0, Tunes.number(Tunes.sources(tune), copy));
        assertEquals(1, Tunes.number(Tunes.sources(tune),
                new OneConnection(Tunes.setting(Register.R8), SQUARE)));
        assertEquals(new Cut(0, 0), Tunes.whole(copy));
        assertTrue(Tunes.repeats(copy));
        assertEquals(List.of(), Check.of(tune));
    }

    /** The rows set the registers copy from frame runs on, and rule 1
     *  excludes them, at every row and at the wrap (rule 1(e)). */
    @Test
    void theRowsSetTheRegistersCopyFromFrameRunsOn() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of(), Check.writing(of(sets, COPIES, sets, sets)));
        assertEquals(List.of("rows 2 to 3: Timer A runs on R8 from row 1, and 2 of them set it",
                "the tune repeats to row 0, and Timer A runs on R8 when its last row has played:"
                        + " the wrap resumes with the timer running from the pass before"),
                Check.writing(of(sets, starts(SQUARE, true), sets, sets)), "a source on R8");
    }

    /** Rule 4: a start of copy from frame follows a row that sets each
     *  register its target writes, the start row or one before it; the
     *  lines come in the order of the target (SPEC.md 6.3 step 2(a)). */
    @Test
    void aStartOfCopyFromFrameBeforeARowSetsItsRegisterIsSaid() {
        Row voice = copies(Tunes.target(17), Tunes.NO_PARTS, new Cut(0, 0));
        Row both = new Row(Map.of(Register.R0, 200), voice.operations(), Set.of(), Map.of());
        String before = "row 0: Timer A starts copy from frame on setVoiceA before a row sets ";
        assertEquals(List.of(before + "R1: its frame value is 0",
                before + "R8: its frame value is 0"), Check.writing(of(both)),
                "the start row sets R0");
        assertEquals(List.of(),
                Check.writing(of(Tunes.row(Map.of(Register.R1, 1, Register.R8, 15)), both)),
                "a row before sets R1 and R8");
        Row unplaced = new Row(Map.of(), Map.of(Timer.A, Tunes.copying(
                Tunes.setting(Register.R8), Prescaler.BY_4, 100, true, false, false,
                Tunes.NO_PARTS, new Cut(0, 0))), Set.of(), Map.of());
        assertEquals(List.of("row 0: Timer A starts copy from frame on setR8 before a row"
                + " sets R8: its frame value is 0"), Check.writing(of(unplaced)));
    }

    /** Through a transformation a frame value is a key: a key above the
     *  last key and an entry above the most of the register are errors of
     *  the start and of a remap, reported at the row that sets the value,
     *  and a value outside its register is the error of its row alone
     *  (SPEC.md 1.11, 3.8.4). */
    @Test
    void aFrameValueThroughATransformationIsAKey() {
        Transformation half = new Transformation("half",
                List.of(0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 40));
        Row copies = copies(Tunes.setting(Register.R8), Tunes.mapping(half), new Cut(0, 0));
        Tune tune = of(Tunes.row(Map.of(Register.R8, 20)), copies,
                Tunes.row(Map.of(Register.R8, 15)), Tunes.row(Map.of(Register.R8, 40)));
        assertEquals(List.of(
                "row 1: Timer A: row 0 sets R8 to 20, which copy from frame on setR8 reads, and a"
                        + " key is 0 to 15",
                "row 1: Timer A: row 2 sets R8 to 15, which maps to 40 on setR8, and the target"
                        + " is 0 to 31",
                "row 3: R8 is 0 to 31, and this row sets it to 40"), Check.of(tune));
        Tune remapped = of(Tunes.row(Map.of(Register.R8, 20)), COPIES,
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Tunes.mapping(half))), Set.of(), Map.of()));
        assertEquals(List.of("row 2: Timer A: start of row 1: row 0 sets R8 to 20, which copy"
                + " from frame on setR8 reads, and a key is 0 to 15"), Check.of(remapped));
    }

    /** Copy from frame is a source of one row: a cut of a start or a recut
     *  outside row 0 is an error (SPEC.md 1.11, 3.8.4). */
    @Test
    void theCutOfCopyFromFrameIsRow0() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("row 1: Timer A: the source has 1 rows and the cut ends at row 1"),
                Check.of(of(sets, copies(Tunes.setting(Register.R8), Tunes.NO_PARTS,
                        new Cut(0, 1)))));
        assertEquals(List.of(
                "row 2: Timer A: start of row 1: the source has 1 rows and the cut begins at"
                        + " row 1",
                "row 2: Timer A: start of row 1: the source has 1 rows and the cut ends at"
                        + " row 1"),
                Check.of(of(sets, COPIES, recuts(1, 1), starts(SQUARE, true))),
                "the square of two rows has row 1");
    }

    // ---------------------------------------------- a sync, SPEC.md 3.9

    /** Rule 1(f): a row that syncs a voice while an effect runs on a
     *  register of the voice's period at step 4 of its frame, copy from
     *  frame included, leaves the sync to the effect; the row that starts
     *  the effect is such a row, and a sync of another voice is within the
     *  rule (SPEC.md 3.9). */
    @Test
    void aSyncOfAVoiceAnEffectRunsOnIsLeftToTheEffect() {
        Row sets = Tunes.row(Map.of(Register.R0, 100, Register.R1, 1));
        Row tone = copies(Tunes.target(14), Tunes.NO_PARTS, new Cut(0, 0));
        Row syncA = new Row(Map.of(), Map.of(), Set.of(Voice.A), Map.of());
        Row syncB = new Row(Map.of(), Map.of(), Set.of(Voice.B), Map.of());
        String left = ", and this row syncs voice A: the frame leaves the sync to the effect";
        assertEquals(List.of("row 2: Timer A runs on R0" + left),
                Check.writing(of(sets, tone, syncA, syncB)), "copy from frame on setToneA");
        Row both = new Row(Map.of(), tone.operations(), Set.of(Voice.A), Map.of());
        assertEquals(List.of("row 1: Timer A runs on R0" + left),
                Check.writing(of(sets, both)), "the row that starts the effect");
        assertEquals(List.of(), Check.writing(of(sets, syncA, syncB)), "no effect on voice A");
        Row sync = copies(Tunes.target(25), Tunes.NO_PARTS, new Cut(0, 0));
        assertEquals(List.of("row 2: Timer A runs on R0" + left),
                Check.writing(of(sets, sync, syncA)), "copy from frame on syncToneA");
    }

    /** A sync length is 1 to 16 steps, and one outside that is an error of
     *  its row after the lines of its timers, in voice order; a voice left
     *  out has a sync length of 1, and a sync length without a sync is
     *  within every rule (SPEC.md 1.6, 1.11, 1.12). */
    @Test
    void aSyncLengthIsOneToSixteenSteps() {
        Row top = new Row(Map.of(), Map.of(), Set.of(Voice.A),
                Map.of(Voice.A, 16, Voice.B, 1, Voice.C, 2));
        assertEquals(List.of(), Check.of(of(top)), "1, 2 and 16 steps");
        assertEquals(List.of(), Check.writing(of(top, Tunes.EMPTY)),
                "a sync length of a voice the row leaves alone");
        assertEquals(1, Tunes.steps(Tunes.EMPTY, Voice.B), "a voice left out");
        Row wrong = new Row(Map.of(Register.R8, 99), Map.of(Timer.A, Tunes.bend(
                Prescaler.BY_4, 400)), Set.of(), Map.of(Voice.C, 0, Voice.A, 17));
        assertEquals(List.of(
                "row 0: R8 is 0 to 31, and this row sets it to 99",
                "row 0: Timer A: a count of 400: a timer's data register is a byte, 0 to"
                        + " 255, and 0 counts 256",
                "row 0: a sync length of 17 for voice A: a sync is 1 to 16 steps",
                "row 0: a sync length of 0 for voice C: a sync is 1 to 16 steps"),
                Check.of(of(wrong)));
    }

    /** A target of a sync writes the registers of a tone target, and is
     *  numbered 25 to 27 (SPEC.md 3.1.2). */
    @Test
    void theTargetsOfASyncAre25To27() {
        for (Voice voice : Voice.values()) {
            Target target = Tunes.target(25 + voice.ordinal());
            assertEquals(new SyncTone(voice), target);
            assertEquals("syncTone" + voice, Tunes.name(target));
            assertEquals(25 + voice.ordinal(), Tunes.number(target));
            assertEquals(Tunes.registers(new SetTone(voice)), Tunes.registers(target));
        }
        assertEquals("no target 28: a tune reaches 0 to 27", String.valueOf(assertThrows(
                IllegalArgumentException.class, () -> Tunes.target(28)).getMessage()));
    }

}
