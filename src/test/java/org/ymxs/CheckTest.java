package org.ymxs;

import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
import org.ymxs.YMXS.Metadata;
import org.ymxs.YMXS.SetTone;
import org.ymxs.YMXS.SetVoice;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;
import org.ymxs.Tunes.Kept;

/**
 * Tests the errors and warnings of {@link Check}. The types do not check
 * anything themselves, so a test can build a tune with errors, and one call
 * reports all of them.
 */
final class CheckTest {

    /** A tune with four errors: the rate, a register value, a count, and a
     *  source with values that are too large for the target. */
    private static Tune broken() {
        Source loud = Tunes.repeating("loud", List.of(200, 0), 0);
        return Lists.tune("", "", "", 0, Tunes.repeating(List.of(
                Tunes.row(Map.of(Register.R8, 99)),
                new Row(Map.of(), Map.of(Timer.A,
                        Lists.start(Tunes.setting(Register.R8), loud, Tunes.retune(Prescaler.BY_4, 400, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of())), 0));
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
        Tune tune = Lists.tune("a tune", "", "", 50, Tunes.repeating(List.of(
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

    private static final Source SQUARE = Tunes.repeating("square", List.of(15, 0), 0);
    private static final Source OTHER = Tunes.repeating("other", List.of(12, 0), 0);
    private static final Source LONGER = Tunes.repeating("longer", List.of(15, 8, 0), 0);
    private static final Source DRUM = Tunes.once("drum", List.of(8, 12, 15, 13));

    /** The end of a warning that depends on an estimate of how long a source
     *  plays (SPEC.md 6.4). */
    private static final String RECKONED = ", which rests on how long a source that plays"
            + " once runs, reckoned from its rate";

    /** A tune with these rows, at 50 Hz, which repeats to row 0. */
    private static Tune of(Row... rows) {
        return Lists.tune("", "", "", 50, Tunes.repeating(List.of(rows), 0));
    }

    private static Row starts(Source source, boolean placeReset) {
        return new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), source, Tunes.retune(Prescaler.BY_4, 100, true, placeReset), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of());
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
                new Row(Map.of(Register.R8, 12), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of(), Check.writing(tune),
                "the row that stops it sets the register back");
    }

    @Test
    void anEffectOnTheEnvelopeShapeLeavesTheRowFree() {
        Source buzzer = Tunes.repeating("buzzer", List.of(10), 0);
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R13), buzzer, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()),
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
        Row elsewhere = new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R9), OTHER, Tunes.retune(Prescaler.BY_4, 100, true, false), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of());
        Tune tune = of(starts(SQUARE, true), elsewhere);
        assertEquals(List.of(), Check.writing(tune),
                "the place is a row number of the source, on any target");
    }

    /** A start of {@code source} on {@code register} on Timer A, with one or
     *  two ticks a frame and both resets. A source of two rows therefore
     *  plays for about two frames (SPEC.md 6.4). */
    private static Row slow(Register register, Source source, boolean deferred) {
        return new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(register), source, Tunes.retune(Prescaler.BY_200, 200, true, true), deferred, Map.of())), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /** A deferred start of {@code source} on {@code register} on Timer A. A
     *  source of up to fifteen rows plays within one frame. */
    private static Row deferring(Register register, Source source) {
        return new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(register), source, Tunes.retune(Prescaler.BY_4, 100, true, true), true, Map.of())), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /** A deferred start waits until the source before it has played once. The
     *  square runs on R8 until row 3, by the estimate, and the drum on R9
     *  from there (SPEC.md 6.3, 6.4). */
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
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()),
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
                new Row(Map.of(), Map.of(Timer.A, Tunes.bend(Prescaler.BY_200, 190)), Set.of(), Map.of(), Set.of(), Set.of()),
                Tunes.row(Map.of(Register.R9, 12)), Tunes.EMPTY);
        assertEquals(List.of("row 3: Timer A runs on R9, and this row sets it" + RECKONED),
                Check.writing(tune), "the retune is of the square, which still runs");
    }

    /** Two timers write the same register from the row where the deferred
     *  start begins. That row is estimated from the rate of the effect before
     *  it. */
    @Test
    void aDeferredStartMeetsAnotherTimerWhereItBegins() {
        Row first = new Row(Map.of(), Map.of(
                Timer.A, Lists.start(Tunes.setting(Register.R9), OTHER, Tunes.retune(Prescaler.BY_200, 200, true, true), false, Map.of()),
                Timer.B, Lists.start(Tunes.setting(Register.R8), SQUARE, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of());
        Tune tune = of(first, deferring(Register.R8, DRUM), Tunes.EMPTY, Tunes.EMPTY);
        assertEquals(List.of("row 3: Timer A starts on R8, where Timer B runs: rule 2 leaves"
                + " the order of two timers writing one register to the writer" + RECKONED),
                Check.writing(tune));
    }

    /** A change on an idle timer sets the values that the timer keeps, and
     *  the timer stays idle. It breaks no rule before the first start, after
     *  a stop, or after its source has ended by the estimate. This is the
     *  same for a count, a mapping and a cut (SPEC.md 1.7). */
    @Test
    void aChangeOfAnIdleTimerIsWithinEveryRule() {
        Row stop = new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of());
        Row drum = new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), DRUM, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())),
                Set.of(), Map.of(), Set.of(), Set.of());
        for (Row change : List.of(new Row(Map.of(), Map.of(Timer.A,
                Tunes.bend(Prescaler.BY_4, 90)), Set.of(), Map.of(), Set.of(), Set.of()), remaps(), recuts(0, 0))) {
            assertEquals(List.of(), Check.writing(of(change)), "before the first start");
            assertEquals(List.of(), Check.writing(of(starts(SQUARE, true), stop, change)),
                    "after a stop");
            assertEquals(List.of(), Check.writing(of(drum, Tunes.EMPTY, change)),
                    "after its source has run out by the reckoning");
        }
    }

    @Test
    void aPlayOnceSourceThatIsOverLeavesTheRegisterToTheRows() {
        // four rows at 4 x 100 end within one frame at 50 Hz
        Row start = new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), DRUM, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of());
        assertEquals(1, Chip.frames(4, Prescaler.BY_4, 100, 50));
        assertEquals(List.of(), Check.writing(of(start, Tunes.row(Map.of(Register.R8, 12)))),
                "the source has run out, so the register is the rows' again");
    }

    @Test
    void whatRestsOnHowLongAPlayOnceSourceRunsSaysSo() {
        // four rows at 200 x 200 play for about four frames at 50 Hz
        Row start = new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), DRUM, Tunes.retune(Prescaler.BY_200, 200, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of());
        Tune tune = of(start, Tunes.row(Map.of(Register.R8, 12)));
        List<String> said = Check.writing(tune);
        assertEquals(1, said.size(), said.toString());
        assertTrue(said.get(0).endsWith("reckoned from its rate"), said.get(0));
        assertEquals(4, Chip.frames(4, Prescaler.BY_200, 200, 50),
                "the frames the reckoning comes to");
    }

    /** The estimate is at most 2^30 frames, so that it fits in its number for
     *  each rate and each source (SPEC.md 1.3, 6.4). */
    @Test
    void theReckoningFitsInItsNumberForEachRate() {
        int most = Integer.MAX_VALUE;
        assertEquals(1_073_740_801, Chip.frames(1024, Prescaler.BY_200, 0, 50_331_600));
        assertEquals(1 << 30, Chip.frames(1024, Prescaler.BY_200, 0, 50_331_648));
        assertEquals(1 << 30, Chip.frames(most, Prescaler.BY_200, 0, most));
        for (int rows : new int[] {47, 48, 83_886, 83_887}) {
            Source drum = new Source("drum", new YMXS.Table<>(
                    java.util.Collections.nCopies(rows, List.of(1)), OptionalInt.empty()));
            Row start = new Row(Map.of(), Map.of(Timer.A, Lists.start(
                    Tunes.setting(Register.R8), drum,
                    Tunes.retune(Prescaler.BY_200, 0, true, true), false, Map.of())),
                    Set.of(), Map.of(), Set.of(), Set.of());
            List<String> said = Check.writing(Lists.tune("", "", "", most, new YMXS.Table<>(
                    List.of(start, Tunes.row(Map.of(Register.R8, 12))), OptionalInt.empty())));
            assertEquals(1, said.size(), rows + " rows: " + said);
        }
    }

    @Test
    void aTuneThatKeepsTheRulesIsPassedInSilence() {
        Tune tune = of(starts(SQUARE, true), Tunes.EMPTY,
                new Row(Map.of(), Map.of(Timer.A, Tunes.bend(Prescaler.BY_4, 90)), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(Register.R8, 12), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of(), Check.writing(tune));
    }

    @Test
    void aRateNo68000ServicesIsAnError() {
        // 2,457,600 / (4 x 1) is 614,400 ticks a second
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A,
                Lists.start(Tunes.setting(Register.R8), SQUARE, Tunes.retune(Prescaler.BY_4, 1, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of("row 0: Timer A: a rate of 614400 ticks a second: a 68000 at"
                + " 8 MHz enters an interrupt and leaves it in 64 cycles, so 125000 a"
                + " second is every cycle it has"), Check.of(tune));
        assertEquals(125000, Chip.MOST_TICKS, "the ticks a second the cycles come to");
    }

    @Test
    void theSlowestRateAnEffectRunsAtIsNoError() {
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A,
                Lists.start(Tunes.setting(Register.R8), SQUARE, Tunes.retune(Prescaler.BY_200, 0, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()));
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
        Row second = new Row(Map.of(), Map.of(Timer.B, Lists.start(Tunes.setting(Register.R8), OTHER, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of());
        assertEquals("row 1: Timer B starts on R8, where Timer A runs: rule 2 leaves the"
                + " order of two timers writing one register to the writer",
                Check.writing(of(starts(SQUARE, true), second)).get(0));
    }

    @Test
    void anEffectRunningAtTheWrapIsSaid() {
        assertEquals(List.of("the tune repeats to row 1, and Timer A runs on R8 when its"
                + " last row has played: the wrap resumes with the timer running from the"
                + " pass before"),
                Check.writing(Lists.tune("", "", "", 50, Tunes.repeating(List.of(starts(SQUARE, true), Tunes.EMPTY), 1))));
        assertEquals(List.of(), Check.writing(of(starts(SQUARE, true))),
                "the row the tune repeats to starts it again");
    }

    @Test
    void aStopOfATimerThisTuneHasNotStartedIsSaid() {
        Row stop = new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of());
        assertEquals(List.of("row 1: Timer A stops an effect this timer has not started"),
                Check.writing(of(Tunes.EMPTY, stop)));
        assertEquals(List.of(), Check.writing(of(stop, Tunes.EMPTY)),
                "the row the tune repeats to stops every effect, started or not");
        assertEquals(List.of(), Check.writing(of(Tunes.EMPTY,
                new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), DRUM, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()), Tunes.EMPTY, stop)),
                "a source that has run out by the reckoning is stopped within rule 3(b)");
    }

    /** The lines that SPEC.md 6.6 quotes for this tune, in the same order. */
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
                // this breaks all five rules, with seven lines, which SPEC.md
                // 6.6 quotes
                assertEquals(quotedBySpec(), said,
                        at + " reports other lines than SPEC.md 6.6 quotes");
                continue;
            }
            assertEquals(List.of(), said, at + " keeps every rule");
        }
        final int all = read;
        assertTrue(all >= 6, () -> "only " + all + " tunes read; the check is asleep");
    }

    /** A tune has 1 to 1,048,576 rows (SPEC.md 1.4, 1.11). */
    @Test
    void aTuneOfMoreRowsThanTheMostIsAnError() {
        for (int rows : new int[] {1048576, 1048577}) {
            Tune tune = Lists.tune("", "", "", 50, new YMXS.Table<>(
                    java.util.Collections.nCopies(rows, Tunes.EMPTY), OptionalInt.empty()));
            assertEquals(rows == 1048576 ? List.of() : List.of(
                    "the tune has 1048577 rows, and a tune has 1 to 1048576"), Check.of(tune));
        }
    }

    /** SPEC.md limits the rows of a tune, and not those of a source. */
    @Test
    void aSourceCanHaveMoreRowsThanATune() {
        assertEquals(List.of(), Check.of(new Source("long", new YMXS.Table<>(
                java.util.Collections.nCopies(Tunes.MOST_ROWS + 1, List.of(8)),
                OptionalInt.empty()))));
    }

    @Test
    void aTableRepeatingPastItsLastRowIsSaid() {
        Tune tune = Lists.tune("", "", "", 50, new YMXS.Table<>(List.of(Tunes.EMPTY), java.util.OptionalInt.of(4)));
        assertEquals(List.of("the tune has 1 rows and repeats to row 4"), Check.of(tune));
    }

    // ------------------------------------- transformations and mappings

    /** A transformation with these entries. */
    private static Transformation transformation(String name, IntUnaryOperator entry,
                                                 int entries) {
        List<Integer> out = new ArrayList<>();
        for (int key = 0; key < entries; key++) {
            out.add(entry.applyAsInt(key));
        }
        return new Transformation(name, out);
    }

    /** A start of {@code source} on {@code target} with {@code mapping}, at
     *  64 ticks a second and with both resets. */
    private static Start mapped(Target target, Source source, Map<Register, Integer> mapping) {
        return Lists.start(target, source, Tunes.retune(Prescaler.BY_200, 192, true, true),
                false, mapping);
    }

    /** With a transformation of 256 entries a source value can be 0 to 255,
     *  also for a register of five bits. With the identity it can only be a
     *  value that fits the register (SPEC.md 3.6.5). */
    @Test
    void aKeyAboveTheRegistersMostIsWrittenThroughATransformation() {
        Source keys = Tunes.repeating("keys", List.of(0, 64, 128, 255), 0);
        Transformation levels = transformation("levels", key -> key / 16, 256);
        Tune through = of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), keys, Lists.through(Register.R8, levels))),
                Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of(), Check.of(through), "every key reaches an entry of 0 to 15");
        Tune bare = of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), keys, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of(
                "row 0: Timer A: a source on setR8 whose row 1 is 64, and the target is 0 to 31",
                "row 0: Timer A: a source on setR8 whose row 2 is 128, and the target is 0 to"
                        + " 31",
                "row 0: Timer A: a source on setR8 whose row 3 is 255, and the target is 0 to"
                        + " 31"), Check.of(bare), "through the identity a value is a volume");
        Tune past = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8),
                Tunes.repeating("keys", List.of(0, 256), 0), Lists.through(Register.R8,
                        levels))), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of("row 0: Timer A: a source on setR8 whose row 1 is 256, and a key"
                + " is 0 to 255"), Check.of(past));
        Tune loud = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8),
                keys, Lists.through(Register.R8, transformation("same", key -> key, 256)))),
                Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of(
                "row 0: Timer A: value 0 of row 1 maps to 64 on setR8, and the target is 0 to"
                        + " 31",
                "row 0: Timer A: value 0 of row 2 maps to 128 on setR8, and the target is 0 to"
                        + " 31",
                "row 0: Timer A: value 0 of row 3 maps to 255 on setR8, and the target is 0 to"
                        + " 31"), Check.of(loud), "an entry is 0 to the register's most");
    }

    /** With {@code V15}, which has 16 entries, a source value for setR8 is 0
     *  to 15. With the identity it is 0 to 31 (SPEC.md 3.6.1, 3.6.5). */
    @Test
    void aKeyAboveTheLastKeyOfATableOf16EntriesIsAnErrorOfAStart() {
        Source keys = Tunes.repeating("keys", List.of(0, 15, 16), 0);
        assertEquals(16, Fade.volumes(15).entries().size());
        assertEquals(List.of("row 0: Timer A: a source on setR8 whose row 2 is 16, and a key is"
                + " 0 to 15"), Check.of(of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), keys, Lists.through(Register.R8,
                        Fade.volumes(15)))), Set.of(), Map.of(), Set.of(), Set.of()))));
        assertEquals(List.of(), Check.of(of(new Row(Map.of(), Map.of(Timer.A,
                mapped(Tunes.setting(Register.R8), keys, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()))),
                "16 is a volume of setR8 through the identity");
    }

    /**
     * A change of the mapping is checked against the start on its timer, both
     * from a row before that start and from one after it. Entry k of
     * {@code up} is k + 16, so value 1 becomes too large for R1, and value 2,
     * which is 16, is past the last key of {@code V10}. The lines are in the
     * order of the rows, then of the values, and begin with the row of the
     * start (SPEC.md 1.12, per timer, step 6). The start sets the identity
     * for every register of its target. A change before it therefore has no
     * effect on the start, and the errors are those of the change.
     */
    @Test
    void aKeyAboveTheLastKeyOfATableOf16EntriesIsAnErrorOfAChange() {
        Transformation up = transformation("up", key -> key + 16, 16);
        Source chord = new Source("chord", Tunes.repeating(List.of(
                List.of(28, 1, 16), List.of(28, 1, 12)), 0));
        Target voice = new YMXS.SetVoice(Voice.A, false);
        Row start = new Row(Map.of(), Map.of(Timer.A, Fade.voice(chord,
                Lists.identity(voice))), Set.of(), Map.of(), Set.of(), Set.of());
        Row remap = new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.on(voice, null,
                up, Fade.volumes(10)))), Set.of(), Map.of(), Set.of(), Set.of());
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
     * Two sources with equal rows and different names are two sources
     * (SPEC.md 1.9). A change of the mapping is checked against each of them
     * once, and the lines begin with the row of the first start of that
     * source with that target and those parts (SPEC.md 1.12, per timer,
     * step 6).
     */
    @Test
    void aChangeAgainstTwoSourcesOfEqualRowsPrefixesTheRowOfEachStart() {
        Source a = Tunes.repeating("a", List.of(16), 0);
        Source b = Tunes.repeating("b", List.of(16), 0);
        Target r8 = Tunes.setting(Register.R8);
        Row remap = new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.through(Register.R8,
                Fade.volumes(15)))), Set.of(), Map.of(), Set.of(), Set.of());
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A, mapped(r8, a,
                        Lists.identity(r8))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, mapped(r8, b,
                        Lists.identity(r8))), Set.of(), Map.of(), Set.of(), Set.of()),
                remap,
                new Row(Map.of(), Map.of(Timer.A, mapped(r8, a,
                        Lists.identity(r8))), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of(
                "row 2: Timer A: start of row 0: a source on setR8 whose row 0 is 16, and a key"
                        + " is 0 to 15",
                "row 2: Timer A: start of row 1: a source on setR8 whose row 0 is 16, and a key"
                        + " is 0 to 15"), Check.of(tune));
        assertEquals("tune 1: row 2: Timer A: start of row 0: a source on setR8 whose row 0"
                + " is 16, and a key is 0 to 15", Check.of(Tunes.multi(tune)).get(0),
                "the prefixes accumulate");
    }

    /** A start of {@code source} on {@code target} with the identity for
     *  every register, at 819 ticks a second and with both resets. */
    private static Start starting(Target target, Source source) {
        return Lists.starting(target, source, Prescaler.BY_50, 60, true, true, false,
                Lists.identity(target), Tunes.whole(source));
    }

    /** A tune with these operations, one map for each row, at 50 Hz, which
     *  repeats to row 0. */
    private static Tune operations(List<Map<Timer, YMXS.Operation>> operations) {
        return of(operations.stream().map(one -> new Row(Map.of(), one, Set.of(), Map.of(), Set.of(), Set.of()))
                .toArray(Row[]::new));
    }

    /** A tune of 12 rows with errors in the changes of the mapping on Timers
     *  A, B and D. Each timer has several targets and sources. One source
     *  starts at two rows, a change comes before a later start, some rows
     *  have equal mappings, and one change is for a register that only one of
     *  the targets writes. Each start sets the identity for every register of
     *  its target. */
    private static Tune remapped() {
        Source lo = Tunes.repeating("lo", List.of(3, 20), 0);
        Source hi = Tunes.repeating("hi", List.of(40, 5), 0);
        Source tone = new Source("tone", Tunes.repeating(List.of(List.of(300, 16),
                List.of(10, 2)), 0));
        Source note = new Source("note", Tunes.repeating(List.of(
                List.of(1, 1, 12), List.of(1, 1, 20)), 0));
        Source envelope = new Source("env", Tunes.repeating(List.of(List.of(255, 0)), 0));
        Transformation up = transformation("up", key -> key + 20, 16);
        Transformation big = transformation("big", key -> key, 256);
        Change upA = Tunes.remap(Lists.through(Register.R8, up));
        Change bigB = Tunes.remap(Lists.through(Register.R8, big));
        Change voiceB = Tunes.remap(Lists.through(Register.R9, Fade.volumes(15)));
        Change upD = Tunes.remap(Map.of(Register.R10, Lists.transformation(up),
                Register.R8, Lists.transformation(up)));
        Change v15D = Tunes.remap(Map.of(Register.R10, Lists.transformation(Fade.volumes(15)),
                Register.R8, Lists.transformation(Fade.volumes(15))));
        Target r8 = Tunes.setting(Register.R8);
        Target r10 = Tunes.setting(Register.R10);
        Map<Timer, Map<Integer, YMXS.Operation>> plan = Map.of(
                Timer.A, Map.of(0, starting(r8, lo), 1, upA,
                        2, starting(new YMXS.SetTone(YMXS.Voice.A, false), tone), 3, upA, 5, upA,
                        6, Tunes.remap(Lists.through(Register.R1, Fade.volumes(15))), 8, upA),
                Timer.B, Map.of(0, starting(new YMXS.SetVoice(YMXS.Voice.B, false), note),
                        4, voiceB, 7, starting(r8, hi), 8, bigB, 9, voiceB, 11, bigB),
                Timer.D, Map.of(0, starting(r10, lo), 1, starting(r8, lo),
                        2, Tunes.remap(Map.of(Register.R10, 0, Register.R8, 0)), 3, upD,
                        4, starting(r10, lo), 5, v15D,
                        6, starting(new YMXS.SetEnvelope(), envelope), 7, upD, 10, v15D));
        List<Map<Timer, YMXS.Operation>> rows = new ArrayList<>();
        for (int at = 0; at < 12; at++) {
            rows.add(new EnumMap<>(Timer.class));
        }
        plan.forEach((timer, row) -> row.forEach((at, effect) -> rows.get(at).put(timer,
                effect)));
        return operations(rows);
    }

    /**
     * A change of the mapping must fit every start on its timer, at any row
     * (SPEC.md 1.12). Each source is checked once with each target, at the
     * row of its first start, in the order of the source rows and values. A
     * register that the change lists has its new part, and any other the part
     * it has at that start. Equal mappings on one timer are checked once.
     */
    @Test
    void changesOnThreeTimersReadEveryStartOnTheirTimer() {
        String twenty = " whose row 1 is 20, and a key is 0 to 15";
        List<String> a = List.of("Timer A: start of row 0: a source on setR8" + twenty,
                "Timer A: start of row 2: value 0 of row 0 maps to 300 on setToneA, and the"
                        + " target is 0 to 255",
                "Timer A: start of row 2: value 1 of row 0 maps to 16 on setToneA, and the"
                        + " target is 0 to 15");
        List<String> d = List.of("Timer D: start of row 0: a source on setR10" + twenty,
                "Timer D: start of row 1: a source on setR8" + twenty);
        String b0 = "Timer B: start of row 0: a source on setVoiceB" + twenty;
        String b7 = "Timer B: start of row 7: value 0 of row 0 maps to 40 on setR8, and the"
                + " target is 0 to 31";
        List<String> said = new ArrayList<>();
        a.forEach(line -> said.add("row 1: " + line));
        said.add("row 2: Timer A: a source on setToneA whose row 0 is 300, and the target is 0"
                + " to 255");
        said.add("row 2: Timer A: a source on setToneA whose row 0 is 16, and the target is 0"
                + " to 15");
        a.forEach(line -> said.add("row 3: " + line));
        d.forEach(line -> said.add("row 3: " + line));
        said.add("row 4: " + b0);
        said.add("row 4: " + b7);
        a.forEach(line -> said.add("row 5: " + line));
        d.forEach(line -> said.add("row 5: " + line));
        said.add("row 6: Timer A: start of row 2: value 0 of row 0 maps to 300 on setToneA,"
                + " and the target is 0 to 255");
        said.add("row 6: Timer A: start of row 2: a source on setToneA whose row 0 is 16, and"
                + " a key is 0 to 15");
        said.add("row 7: Timer B: a source on setR8 whose row 0 is 40, and the target is 0 to"
                + " 31");
        d.forEach(line -> said.add("row 7: " + line));
        a.forEach(line -> said.add("row 8: " + line));
        said.add("row 8: " + b7);
        said.add("row 9: " + b0);
        said.add("row 9: " + b7);
        d.forEach(line -> said.add("row 10: " + line));
        said.add("row 11: " + b7);
        assertEquals(said, Check.of(remapped()));
    }

    /** A note for a voice, with {@code rows} rows. The fine tone goes up by
     *  {@code step} each row, modulo 256. The coarse tone and the volume are
     *  the row modulo 16. */
    private static Source note(String name, int rows, int step) {
        List<List<Integer>> values = new ArrayList<>();
        for (int at = 0; at < rows; at++) {
            values.add(List.of(at * step % 256, at % 16, at % 16));
        }
        return new Source(name, Tunes.repeating(values, 0));
    }

    /** A large tune without errors: 16,384 rows, in 128 patterns of 128.
     *  Timers A, B and D start a source every 8 rows, A and B on a voice and
     *  D on R10. In each 8 rows each timer changes the part of its volume
     *  three times, to one of four transformations. That makes 18,432
     *  changes. */
    private static Tune song() {
        Source lead = note("lead", 512, 3);
        List<List<Source>> voices = List.of(List.of(lead, note("pad", 384, 5)),
                List.of(note("bass", 640, 7), lead));
        List<Integer> levels = new ArrayList<>();
        for (int at = 0; at < 256; at++) {
            levels.add(at % 16);
        }
        Source drum = Tunes.repeating("drum", levels, 0);
        List<Transformation> volumes = List.of(Fade.volumes(15), Fade.volumes(11),
                Fade.volumes(7), Fade.volumes(3));
        List<Map<Timer, YMXS.Operation>> rows = new ArrayList<>();
        for (int at = 0; at < 16384; at++) {
            rows.add(new EnumMap<>(Timer.class));
        }
        for (int block = 0; block < rows.size() / 8; block++) {
            Map<Timer, YMXS.Operation> starts = rows.get(block * 8);
            starts.put(Timer.A, starting(new YMXS.SetVoice(YMXS.Voice.A, false),
                    voices.get(0).get(block % 2)));
            starts.put(Timer.B, starting(new YMXS.SetVoice(YMXS.Voice.B, false),
                    voices.get(1).get(block % 2)));
            starts.put(Timer.D, starting(Tunes.setting(Register.R10), drum));
            for (int k = 0; k < 3; k++) {
                Transformation volume = volumes.get((block * 3 + k) % volumes.size());
                Map<Timer, YMXS.Operation> remaps = rows.get(block * 8 + 2 + 2 * k);
                remaps.put(Timer.A, Tunes.remap(Lists.through(Register.R8, volume)));
                remaps.put(Timer.B, Tunes.remap(Lists.through(Register.R9, volume)));
                remaps.put(Timer.D, Tunes.remap(Lists.through(Register.R10, volume)));
            }
        }
        return operations(rows);
    }

    /**
     * Counts the work of the check for that tune. For each timer with a
     * change of the mapping it goes through the rows once to find the starts,
     * and reads each start once. It then checks each of the four mappings
     * once against those starts: 896 source rows on Timer A (lead and pad),
     * 1,152 on Timer B (bass and lead) and 256 on Timer D (drum). A check of
     * every change against every start would read 18,432 x 2,048 starts and
     * 6,144 x 2,304 source rows.
     */
    @Test
    void aTuneCheckReadsEachStartOnceAndEachMappingOnceATimer() {
        Check.Work work = new Check.Work();
        assertEquals(List.of(), Check.of(song(), work), "the song reads clean");
        assertEquals(List.of(3 * 16384, 6144, 4 * (896 + 1152 + 256)),
                List.of(work.rows, work.starts, work.sources),
                "the rows, the starts and the source rows read");
    }

    /** A tune with 4,096 starts on Timer A, each of another source with 64
     *  rows on R8. All sources have the name s. With {@code remaps} a change
     *  sets the part of R8 to the identity after every 64th start. */
    private static Tune distinct(boolean remaps) {
        List<Source> sources = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < 4096; i++) {
            List<Integer> values = new ArrayList<>(java.util.Collections.nCopies(61, 0));
            values.addAll(List.of(i / 256 % 16, i / 16 % 16, i % 16));
            sources.add(Tunes.repeating("s", values, 0));
            rows.add(new Row(Map.of(), Map.of(Timer.A, Tunes.starting(i + 1,
                    Tunes.setting(Register.R8), Prescaler.BY_50, 60, true, true, false,
                    Map.of(), new Cut(0, 63))), Set.of(), Map.of(), Set.of(), Set.of()));
            rows.add(remaps && i % 64 == 0 ? new Row(Map.of(), Map.of(Timer.A,
                    Tunes.remap(Map.of(Register.R8, Tunes.IDENTITY))), Set.of(), Map.of(), Set.of(), Set.of())
                    : Tunes.EMPTY);
        }
        return new Tune(new Metadata("", "", ""), 50, sources, List.of(), Tunes.repeating(rows, 0));
    }

    /** The check reads the starts on a timer only where the timer has a
     *  change of the mapping. It then reads each of the 4,096 starts once,
     *  and checks the mapping once against the 4,096 sources. */
    @Test
    void distinctSourcesOfOneNameAndRowCountAreReadOnce() {
        Check.Work work = new Check.Work();
        Check.of(distinct(false), work);
        assertEquals(List.of(0, 0, 0), List.of(work.rows, work.starts, work.sources),
                "a tune without a change of the mapping");
        work = new Check.Work();
        assertEquals(List.of(), Check.of(distinct(true), work), "the tune reads clean");
        assertEquals(List.of(8192, 4096, 4096 * 64),
                List.of(work.rows, work.starts, work.sources),
                "the rows, the starts and the source rows read");
    }

    /**
     * A transformation with 0 or 257 entries has an error for that number.
     * Its keys are then not checked, for a start or a change (SPEC.md 1.11,
     * 1.12, per tune, step 2). The value 300 would be past the last key of
     * the second.
     */
    @Test
    void aTransformationOf0Or257EntriesHasTheLineOfItsCountAlone() {
        Source keys = Tunes.repeating("keys", List.of(0, 300), 0);
        for (int entries : List.of(0, 257)) {
            Transformation odd = transformation("odd", key -> key % 256, entries);
            Tune tune = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(
                            Register.R8), keys, Lists.through(Register.R8, odd))), Set.of(),
                            Map.of(), Set.of(), Set.of()),
                    new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.through(Register.R8,
                            odd))), Set.of(), Map.of(), Set.of(), Set.of()));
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
     * A name with a line feed or a carriage return is written with {@code \n}
     * or {@code \r}, so that a message is always one line. Here it is the
     * name of a transformation (SPEC.md 1.12, json.md 8.1, csv.md 5.1).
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
                            mapped(Tunes.setting(Register.R8), SQUARE, Lists.through(
                                    Register.R8, odd))), Set.of(), Map.of(), Set.of(), Set.of()))));
        }
    }

    /** A table with one entry has only key 0. The value 1 is past its last
     *  key, and the entry 40 is too large for R8. For a start all errors of
     *  the keys come before those of the mapped values (SPEC.md 1.12, source
     *  checks, step 4). */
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
                        Lists.through(Register.R8, one))), Set.of(), Map.of(), Set.of(), Set.of()))));
    }

    /**
     * A table with 16 entries of which entry 1 is 300. That entry is an
     * error, and the source values are still checked: key 0 has the entry 40,
     * which is too large for R8, key 1 is skipped because its entry is wrong,
     * and 20 is past the last key. A start and a change have the same errors
     * (SPEC.md 1.12).
     */
    @Test
    void aTableOfOneEntryOutsideAByteReadsTheEntriesOfTheOtherKeys() {
        Transformation bad = new Transformation("v", new ArrayList<>(
                transformation("", key -> key - 2, 16).entries()));
        bad.entries().set(0, 40);
        bad.entries().set(1, 300);
        Source keys = Tunes.repeating("s", List.of(0, 1, 20), 0);
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8),
                        keys, Lists.through(Register.R8, bad))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.through(Register.R8,
                        bad))), Set.of(), Map.of(), Set.of(), Set.of()));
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

    /** Two tables with the same name, one of 16 and one of 256 entries, are
     *  two transformations, also where their first 16 entries are equal
     *  (SPEC.md 3.6.1). */
    @Test
    void aTableOf16EntriesAndOneOf256OfOneNameAreTwoTransformations() {
        Transformation short16 = transformation("V15", key -> key, 16);
        Transformation long256 = transformation("V15", key -> key, 256);
        assertEquals(short16.entries(), long256.entries().subList(0, 16));
        assertTrue(!short16.equals(long256), "the entries differ in number");
        Tune tune = of(new Row(Map.of(), Map.of(Timer.A, mapped(Tunes.setting(Register.R8),
                        SQUARE, Lists.through(Register.R8, short16))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.through(Register.R8,
                        long256))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.through(Register.R8,
                        short16))), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of(short16, long256), tune.transformations());
        assertEquals(Map.of(Register.R8, 2), Tunes.rows(tune).get(1).operations()
                .get(Timer.A) instanceof Change change ? change.mapping() : Map.of());
        assertEquals(List.of(), Check.of(tune));
    }

    /**
     * The order of the errors (SPEC.md 1.12). Those of the transformations
     * come before those of the rows. A start has first those of its source,
     * its keys and its mapped values, and then those of the numbers in its
     * mapping. A change has those of its numbers first, and then those of the
     * values, for each start, with the row of that start. {@code broken} has
     * a wrong number of entries, so its keys are not checked. A part without
     * a transformation in the tune has no check of its values either.
     */
    @Test
    void theErrorsOfTransformationsAndMappingsComeInTheOrderOfOneTwelve() {
        Transformation broken = new Transformation("broken", new ArrayList<>(
                transformation("", key -> key % 256, 257).entries()));
        broken.entries().set(3, 300);
        broken.entries().set(7, -1);
        Transformation same = transformation("same", key -> key, 256);
        Transformation sixteen = transformation("sixteen", key -> key, 16);
        Source chord = new Source("chord", Tunes.repeating(List.of(
                List.of(300, 1, 40), List.of(10, 20, 20)), 0));
        Source loud = Tunes.repeating("loud", List.of(5, 300), 0);
        Source under = Tunes.repeating("under", List.of(-3), 0);
        Source high = Tunes.repeating("high", List.of(40, 2), 0);
        Source keys = Tunes.repeating("keys", List.of(16), 0);
        Change rate = Tunes.retune(Prescaler.BY_200, 192, true, true);
        Tune tune = new Tune(new Metadata("", "", ""), 0, List.of(chord, loud, under, high, keys),
                List.of(same, broken, sixteen), Tunes.repeating(List.of(
                new Row(Map.of(Register.R8, 99), Map.of(
                        Timer.A, Tunes.starting(1, new YMXS.SetVoice(Voice.A, false),
                                Prescaler.BY_200, 400, true, true, false, Map.of(Register.R0, 0,
                                        Register.R1, 1, Register.R8, 1), new Cut(0, 1)),
                        Timer.B, Tunes.starting(2, Tunes.setting(Register.R8), Prescaler.BY_200,
                                192, true, true, false, Map.of(Register.R8, 2), new Cut(0, 1)),
                        Timer.C, Tunes.starting(3, Tunes.setting(Register.R9), Prescaler.BY_200,
                                192, true, true, false, Map.of(Register.R9, 5), new Cut(0, 0))),
                        Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Map.of(Register.R0, 0,
                        Register.R1, 0)), Timer.D, Tunes.remap(Map.of(Register.R0, 0))),
                        Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(
                        Timer.A, Tunes.starting(4, Tunes.setting(Register.R10),
                                rate.prescaler().orElseThrow(), 192, true, true, false,
                                Map.of(Register.R10, 0), new Cut(0, 1)),
                        Timer.B, Tunes.starting(5, Tunes.setting(Register.R9),
                                rate.prescaler().orElseThrow(), 192, true, true, false,
                                Map.of(Register.R9, 3), new Cut(0, 0))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Map.of(Register.R0, 0,
                        Register.R1, 0, Register.R8, 3))), Set.of(), Map.of(), Set.of(), Set.of())), 0));
        String a0 = "Timer A: start of row 0: ";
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
                "row 0: Timer C: a mapping through transformation 5, and the tune has 3",
                "row 1: " + a0 + "value 0 of row 0 maps to 300 on setVoiceA, and the target is"
                        + " 0 to 255",
                "row 1: " + a0 + "value 2 of row 0 maps to 40 on setVoiceA, and the target is"
                        + " 0 to 31",
                "row 1: " + a0 + "value 1 of row 1 maps to 20 on setVoiceA, and the target is"
                        + " 0 to 15",
                "row 1: Timer A: start of row 2: value 0 of row 0 maps to 40 on setR10, and the"
                        + " target is 0 to 31",
                "row 2: Timer A: a source on setR10 whose row 0 is 40, and the target is 0 to"
                        + " 31",
                "row 2: Timer B: a source on setR9 whose row 0 is 16, and a key is 0 to 15",
                "row 3: " + a0 + "value 0 of row 0 maps to 300 on setVoiceA, and the target is"
                        + " 0 to 255",
                "row 3: " + a0 + "a source on setVoiceA whose row 0 is 40, and a key is 0 to"
                        + " 15",
                "row 3: " + a0 + "value 1 of row 1 maps to 20 on setVoiceA, and the target is"
                        + " 0 to 15",
                "row 3: " + a0 + "a source on setVoiceA whose row 1 is 20, and a key is 0 to"
                        + " 15",
                "row 3: Timer A: start of row 2: value 0 of row 0 maps to 40 on setR10, and the"
                        + " target is 0 to 31"),
                Check.of(tune));
    }

    // ------------------------------- the lists of a tune, SPEC.md 1.9, 1.11

    /** A tune with these lists and rows at 50 Hz, which repeats to row 0. */
    private static Tune listed(List<Source> sources, List<Transformation> transformations,
                               Row... rows) {
        return new Tune(new Metadata("", "", ""), 50, sources, transformations,
                Tunes.repeating(List.of(rows), 0));
    }

    /** A row with {@code operation} on Timer {@code timer}. */
    private static Row on(Timer timer, YMXS.Operation operation) {
        return new Row(Map.of(), Map.of(timer, operation), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /** A start of source {@code source} with {@code mapping} and {@code cut},
     *  at 4 and 100 and with both resets. An empty {@code target} is the
     *  target that the timer keeps. */
    private static Start numbered(int source, Optional<Target> target,
                                  Map<Register, Integer> mapping, Cut cut) {
        return new Start(source, target, false, new Change(Optional.of(Prescaler.BY_4),
                OptionalInt.of(100), mapping, Optional.of(cut), true, true));
    }

    /** A source that no row starts and a transformation that no row uses are
     *  part of the tune, and are not reported. Two sources with one name are
     *  two sources (SPEC.md 1.9). */
    @Test
    void aSourceNoRowStartsAndATransformationNoPartSelectsAreInTheTune() {
        Source twin = Tunes.repeating("square", List.of(12, 0), 0);
        Tune tune = listed(List.of(SQUARE, OTHER, twin), List.of(Fade.volumes(15)),
                on(Timer.A, numbered(1, Optional.of(Tunes.setting(Register.R8)), Map.of(),
                        new Cut(0, 1))));
        assertEquals(List.of(), Check.of(tune));
        assertEquals(List.of(SQUARE, OTHER, twin), tune.sources());
        assertEquals(SQUARE, Tunes.source(tune, 1));
        assertEquals(twin, Tunes.source(tune, 3));
        assertEquals(null, Tunes.source(tune, 0), "copy from frame");
    }

    /** A start with the number of a source that the tune does not have is an
     *  error. What depends on that source, such as its cut, is then not
     *  checked (SPEC.md 1.11, 1.12). */
    @Test
    void aStartOfASourceOutsideTheTuneIsAnError() {
        Target r8 = Tunes.setting(Register.R8);
        Tune tune = listed(List.of(SQUARE), List.of(),
                on(Timer.A, numbered(2, Optional.of(r8), Map.of(), new Cut(0, 5))),
                on(Timer.B, numbered(-1, Optional.of(r8), Map.of(), new Cut(0, 0))),
                on(Timer.A, Tunes.recut(new Cut(0, 4))));
        assertEquals(List.of(
                "row 0: Timer A: a start of source 2, and the tune has 1",
                "row 1: Timer B: a start of source -1, and the tune has 1"), Check.of(tune),
                "a change of the cut reads no start of a source outside the tune");
        assertEquals(List.of(), Check.of(listed(List.of(SQUARE), List.of(),
                on(Timer.A, numbered(0, Optional.of(r8), Map.of(), new Cut(0, 0))),
                on(Timer.B, numbered(1, Optional.of(r8), Map.of(), new Cut(0, 1))))),
                "0 is copy from frame, and 1 the one source");
    }

    /** A start without a target is an error where the timer does not keep one
     *  either. The line comes after that of the source, and before those of
     *  the prescaler and the count. After an earlier start on the timer such
     *  a start uses the target of that one (SPEC.md 1.7, 1.11). */
    @Test
    void aStartOfNoTargetWhereTheTimerKeepsNoneIsAnError() {
        String none = "a start of no target, and this timer keeps none";
        assertEquals(List.of("row 0: Timer A: " + none), Check.of(listed(List.of(SQUARE),
                List.of(), on(Timer.A, numbered(1, Optional.empty(), Map.of(),
                        new Cut(0, 5))))), "the cut rests on a target");
        assertEquals(List.of("row 0: Timer A: a start of source 3, and the tune has 1",
                "row 0: Timer A: " + none,
                "row 0: Timer A: a start of no prescaler, and this timer keeps none",
                "row 0: Timer A: a start of no count, and this timer keeps none"),
                Check.of(listed(List.of(SQUARE), List.of(), on(Timer.A, new Start(3,
                        Optional.empty(), false, new Change(Optional.empty(),
                        OptionalInt.empty(), Map.of(), Optional.empty(), true, true))))));
        Tune kept = listed(List.of(SQUARE, LONGER), List.of(),
                on(Timer.A, numbered(1, Optional.of(Tunes.setting(Register.R8)), Map.of(),
                        new Cut(0, 1))), on(Timer.A, Tunes.STOP),
                on(Timer.A, numbered(2, Optional.empty(), Map.of(), new Cut(0, 2))));
        assertEquals(List.of(), Check.of(kept), "the timer keeps setR8 through the stop");
        assertEquals(Optional.of(Tunes.setting(Register.R8)),
                Tunes.kept(Tunes.rows(kept)).get(2).getOrDefault(Timer.A, Kept.NONE).target());
    }

    /** The rows of a source have one, two or three values, all the same
     *  number, and the target of a start needs that number. Each error is a
     *  line for the source of the start. It comes after the errors of its
     *  table and before those of a value below 0, and the mapped values are
     *  then not checked. Copy from frame always has the number that its
     *  target needs. A change of the mapping is only checked against starts
     *  whose source and target agree (SPEC.md 1.11, 1.12). */
    @Test
    void aSourceOfAnotherWidthThanItsTargetIsAnError() {
        Source pair = new Source("pair", Tunes.repeating(List.of(List.of(1, -2),
                List.of(300, 4)), 0));
        Source wide = new Source("wide", Tunes.repeating(List.of(List.of(1, 2, 3, 4)), 0));
        Source mixed = new Source("mixed", Tunes.repeating(List.of(List.of(1, 2),
                List.of(1, 2, 3), List.of(1)), 0));
        Source hollow = new Source("hollow", Tunes.repeating(List.of(List.of()), 0));
        Tune tune = listed(List.of(pair, wide, mixed, hollow), List.of(),
                on(Timer.A, numbered(1, Optional.of(Tunes.setting(Register.R8)), Map.of(),
                        new Cut(0, 1))),
                on(Timer.B, numbered(2, Optional.of(new YMXS.SetVoice(Voice.A, false)), Map.of(),
                        new Cut(0, 0))),
                on(Timer.C, numbered(3, Optional.of(new YMXS.SetTone(Voice.B, false)), Map.of(),
                        new Cut(0, 2))),
                on(Timer.D, numbered(4, Optional.of(Tunes.setting(Register.R9)), Map.of(),
                        new Cut(0, 0))),
                on(Timer.A, Tunes.remap(Map.of(Register.R8, 0))));
        assertEquals(List.of(
                "row 0: Timer A: a source of 2 values a row on setR8, which reads 1",
                "row 0: Timer A: row 0 is -2, and a register is 0 upward",
                "row 1: Timer B: row 0 has 4 values, and a row of a source has 1 to 3",
                "row 1: Timer B: a source of 4 values a row on setVoiceA, which reads 3",
                "row 2: Timer C: the source has rows of 2 and of 3 values, and a source has one"
                        + " width",
                "row 3: Timer D: row 0 has 0 values, and a row of a source has 1 to 3",
                "row 3: Timer D: a source of 0 values a row on setR9, which reads 1"),
                Check.of(tune), "300 on setR8 rests on the width");
        assertEquals(List.of("row 0 has 4 values, and a row of a source has 1 to 3"),
                Check.of(wide));
        assertEquals(List.of(), Check.of(listed(List.of(), List.of(),
                Tunes.row(Map.of(Register.R0, 1, Register.R1, 1, Register.R8, 1)),
                on(Timer.A, numbered(0, Optional.of(new YMXS.SetVoice(Voice.A, false)), Map.of(),
                        new Cut(0, 0))))), "copy from frame on a target of three registers");
    }

    /** A part that is not a transformation of the tune is an error of a start
     *  or a change, with a line for each part, in the order of the registers.
     *  For a start it comes after the errors of the source, and for a change
     *  before those of the values. The values of such a part are not checked.
     *  A part of a register that the target does not write is kept, and not
     *  checked (SPEC.md 1.11, 1.12). */
    @Test
    void aPartOutsideTheTransformationsOfTheTuneIsAnError() {
        Source keys = Tunes.repeating("keys", List.of(99, 0), 0);
        Tune tune = listed(List.of(keys), List.of(Fade.volumes(15)),
                on(Timer.A, numbered(1, Optional.of(Tunes.setting(Register.R8)),
                        Map.of(Register.R8, 2, Register.R0, -1), new Cut(0, 2))),
                on(Timer.A, Tunes.remap(Map.of(Register.R10, 3))),
                on(Timer.A, Tunes.remap(Map.of(Register.R8, 1))));
        assertEquals(List.of(
                "row 0: Timer A: the source has 2 rows and the cut ends at row 2",
                "row 0: Timer A: a mapping through transformation -1, and the tune has 1",
                "row 0: Timer A: a mapping through transformation 2, and the tune has 1",
                "row 1: Timer A: a mapping through transformation 3, and the tune has 1",
                "row 2: Timer A: start of row 0: a source on setR8 whose row 0 is 99, and a key"
                        + " is 0 to 15"), Check.of(tune));
        Tune elsewhere = listed(List.of(SQUARE), List.of(Fade.volumes(15)),
                on(Timer.A, numbered(1, Optional.of(Tunes.setting(Register.R8)), Map.of(),
                        new Cut(0, 1))), on(Timer.A, Tunes.remap(Map.of(Register.R10, 1))));
        assertEquals(List.of(), Check.of(elsewhere), "setR8 leaves R10 alone");
        assertEquals(1, Tunes.kept(Tunes.rows(elsewhere)).get(1)
                .getOrDefault(Timer.A, Kept.NONE).part(Register.R10),
                "and the timer keeps the part");
    }

    /** The fade of SPEC.md 3.6.6, and a start of setVoiceA with a
     *  transformation for only the volume, have no errors and no warnings. */
    @Test
    void aFadeKeepsEveryConditionAndEveryRule() {
        for (Tune tune : List.of(Fade.tune(), Fade.wide())) {
            assertEquals(List.of(), Check.of(tune), tune.metadata().title());
            assertEquals(List.of(), Check.writing(tune), tune.metadata().title());
        }
    }

    /** A row that changes the part of R8 on Timer A to the identity. */
    private static Row remaps() {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Map.of(Register.R8,
                Tunes.IDENTITY))), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /** An effect keeps running when its mapping changes. The rows before and
     *  after the change that set its register are therefore one warning
     *  (SPEC.md 6.3 step 2(c)). */
    @Test
    void aChangeOfTheMappingLeavesTheRunAsItWas() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("rows 1 to 3: Timer A runs on R8 from row 0, and 2 of them set"
                + " it"), Check.writing(of(starts(SQUARE, true), sets, remaps(), sets)));
    }

    @Test
    void aChangeOfTheMappingLeavesTheStartPending() {
        Tune tune = of(slow(Register.R8, SQUARE, false), deferring(Register.R9, DRUM),
                remaps(), Tunes.row(Map.of(Register.R9, 12)), Tunes.EMPTY);
        assertEquals(List.of("row 3: Timer A runs on R9, and this row sets it" + RECKONED),
                Check.writing(tune), "the change is of the square, which still runs");
    }

    /** Rule 1(d) at the repeat row. With a change of only the mapping, the
     *  cut or a reset there, the effect of the last pass goes on, which is a
     *  warning. A change with a prescaler or a count there writes the timer,
     *  and has no warning (SPEC.md 6.3 step 5). */
    @Test
    void aChangeOfTheMappingAtTheRepeatRowLeavesTheWrapToTheRule() {
        String wraps = "the tune repeats to row 1, and Timer A runs on R8 when its last row"
                + " has played: the wrap resumes with the timer running from the pass before";
        assertEquals(List.of(wraps), Check.writing(Lists.tune(50,
                Tunes.repeating(List.of(starts(SQUARE, true), remaps()), 1))));
        Change place = new Change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.empty(), false, true);
        assertEquals(List.of(wraps), Check.writing(Lists.tune(50,
                Tunes.repeating(List.of(starts(SQUARE, true), new Row(Map.of(),
                        Map.of(Timer.A, place), Set.of(), Map.of(), Set.of(), Set.of())), 1))),
                "a change of the place's reset alone");
        Change timer = new Change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.empty(), true, false);
        assertEquals(List.of(), Check.writing(Lists.tune(50,
                Tunes.repeating(List.of(starts(SQUARE, true), new Row(Map.of(),
                        Map.of(Timer.A, timer), Set.of(), Map.of(), Set.of(), Set.of())), 1))),
                "a change of the timer's reset alone restarts the timer");
        assertEquals(List.of(), Check.writing(Lists.tune(50,
                Tunes.repeating(List.of(starts(SQUARE, true), new Row(Map.of(),
                        Map.of(Timer.A, Tunes.bend(Prescaler.BY_4, 90)), Set.of(), Map.of(), Set.of(), Set.of())),
                        1))));
        Change prescaler = new Change(Optional.of(Prescaler.BY_10), OptionalInt.empty(),
                Map.of(), Optional.empty(), false, false);
        assertEquals(List.of(), Check.writing(Lists.tune(50,
                Tunes.repeating(List.of(starts(SQUARE, true), new Row(Map.of(),
                        Map.of(Timer.A, prescaler), Set.of(), Map.of(), Set.of(), Set.of())), 1))),
                "a change of the prescaler alone");
    }

    /** An effect runs on every register of its target. A mapping changes only
     *  the values (SPEC.md 6.2(b)). A start of setVoiceA with a
     *  transformation for the volume therefore runs on R8, for rules 1 and 2.
     */
    @Test
    void anEffectThroughAMappingRunsOnTheRegistersOfItsTarget() {
        Tune one = of(new Row(Map.of(), Map.of(Timer.A, Fade.voice(Fade.NOTE, Fade.volume(5))),
                        Set.of(), Map.of(), Set.of(), Set.of()),
                Tunes.row(Map.of(Register.R8, 12)));
        List<String> said = Check.writing(one);
        assertEquals(1, said.size(), said.toString());
        assertTrue(said.get(0).startsWith("row 1: Timer A runs on R")
                && said.get(0).endsWith(", and this row sets it"), said.get(0));
        Tune two = of(new Row(Map.of(), Map.of(Timer.A, Fade.voice(Fade.NOTE, Fade.volume(5))),
                        Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.B, mapped(Tunes.setting(Register.R8), SQUARE,
                        Lists.through(Register.R8, Fade.volumes(10)))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.B, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of("row 1: Timer B starts on R8, where Timer A runs: rule 2 leaves"
                + " the order of two timers writing one register to the writer"),
                Check.writing(two));
    }

    // ------------------------------------ the values a timer keeps, SPEC.md 1.7

    /** A change with these fields and resets. */
    private static Change change(Optional<Prescaler> prescaler, OptionalInt count,
                                 Map<Register, Integer> mapping, Optional<Cut> cut,
                                 boolean timerReset, boolean placeReset) {
        return new Change(prescaler, count, mapping, cut, timerReset, placeReset);
    }

    /** A change with only these resets. */
    private static Change resets(boolean timerReset, boolean placeReset) {
        return change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.empty(), timerReset, placeReset);
    }

    /** A start of {@code source} on setR8 on Timer A with the fields of
     *  {@code change}. */
    private static Row bare(Source source, Change change) {
        return new Row(Map.of(), Map.of(Timer.A, new Start(Lists.source(source),
                Optional.of(Tunes.setting(Register.R8)), false, change)), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /** A row with {@code operation} on Timer A. */
    private static Row on(YMXS.Operation operation) {
        return new Row(Map.of(), Map.of(Timer.A, operation), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /**
     * A start without a prescaler or a count uses those that its timer keeps.
     * It is an error where the timer does not keep one. The line of the
     * prescaler comes first, then that of the count. The values of a timer
     * are read in row order from row 0, so a change after the start is too
     * late (SPEC.md 1.11, 1.12, per timer).
     */
    @Test
    void aStartOfNoPrescalerOrNoCountWhereTheTimerKeepsNoneIsAnError() {
        String prescaler = "row 0: Timer A: a start of no prescaler, and this timer keeps none";
        String count = "row 0: Timer A: a start of no count, and this timer keeps none";
        assertEquals(List.of(prescaler, count), Check.of(of(bare(SQUARE, resets(true, true)))));
        assertEquals(List.of(prescaler, "row 0: Timer A: a count of 400: a timer's data"
                + " register is a byte, 0 to 255, and 0 counts 256"),
                Check.of(of(bare(SQUARE, change(Optional.empty(), OptionalInt.of(400),
                        Map.of(), Optional.empty(), true, true)))),
                "the count of the start follows the line of the prescaler");
        assertEquals(List.of(count), Check.of(of(bare(SQUARE, change(
                Optional.of(Prescaler.BY_4), OptionalInt.empty(), Map.of(),
                Optional.empty(), true, true)))));
        assertEquals(List.of(), Check.of(of(on(Tunes.bend(Prescaler.BY_4, 100)),
                bare(SQUARE, resets(true, true)))), "a change before the start");
        assertEquals(List.of(prescaler, count), Check.of(of(bare(SQUARE, resets(true, true)),
                on(Tunes.bend(Prescaler.BY_4, 100)))), "a change after the start");
        assertEquals(List.of(), Check.of(of(starts(SQUARE, true), on(Tunes.STOP),
                bare(OTHER, resets(true, true)))),
                "a stop leaves the values the timer keeps");
    }

    /** A change sets a field or a reset. Without either it is an error, and
     *  with only a reset it restarts the source (SPEC.md 1.11). */
    @Test
    void aChangeOfNoFieldAndNoResetIsAnError() {
        assertEquals(List.of("row 1: Timer A: a change of no field and no reset: a change sets"
                + " one at least"), Check.of(of(starts(SQUARE, true), on(resets(false, false)))));
        assertEquals(List.of(), Check.of(of(starts(SQUARE, true), on(resets(false, true)))));
        assertEquals(List.of(), Check.of(of(starts(SQUARE, true), on(resets(true, false)))));
    }

    /**
     * The rate of a change comes from the prescaler and the count that the
     * timer has after it. A change of only the count, to 1 with a prescaler
     * of 4, makes 614,400 ticks a second, which is an error. A later change
     * of only the mapping does not repeat that error. A count outside 0 to
     * 255 is an error of the count only (SPEC.md 1.11, 1.12, per timer).
     */
    @Test
    void theRateOfAChangeIsTheRateItsTimerKeeps() {
        String rate = "Timer A: a rate of 614400 ticks a second: a 68000 at 8 MHz enters an"
                + " interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it"
                + " has";
        Change count = change(Optional.empty(), OptionalInt.of(1), Map.of(),
                Optional.empty(), false, false);
        assertEquals(List.of("row 1: " + rate),
                Check.of(of(starts(SQUARE, true), on(count), remaps())),
                "a change of the count alone, then a change of the mapping alone");
        assertEquals(List.of("row 1: Timer A: a count of 300: a timer's data register is a"
                + " byte, 0 to 255, and 0 counts 256"),
                Check.of(of(starts(SQUARE, true), on(Tunes.bend(Prescaler.BY_4, 300)))));
        assertEquals(List.of("row 1: " + rate), Check.of(of(on(count), bare(SQUARE,
                change(Optional.of(Prescaler.BY_4), OptionalInt.empty(), Map.of(),
                        Optional.empty(), true, true)))), "the rate of a start");
    }

    /**
     * A start without a mapping uses the one that its timer keeps. Here a
     * change on an idle timer sets {@code V15}, and then a source starts
     * whose first value is 16. The key is an error at the start, and at the
     * change with the row of the start (SPEC.md 1.11).
     */
    @Test
    void theMappingOfAStartWithoutOneIsTheMappingItsTimerKeeps() {
        Source keys = Tunes.repeating("keys", List.of(16), 0);
        String key = "a source on setR8 whose row 0 is 16, and a key is 0 to 15";
        Tune tune = of(on(Tunes.remap(Lists.through(Register.R8, Fade.volumes(15)))),
                bare(keys, Tunes.retune(Prescaler.BY_4, 100, true, true)));
        assertEquals(List.of("row 0: Timer A: start of row 1: " + key, "row 1: Timer A: " + key),
                Check.of(tune));
        assertEquals(List.of("row 0: Timer A: start of row 2: " + key),
                Check.of(of(on(Tunes.remap(Lists.through(Register.R8, Fade.volumes(15)))),
                        on(Tunes.remap(Map.of(Register.R8, Tunes.IDENTITY))), bare(keys,
                                Tunes.retune(Prescaler.BY_4, 100, true, true)))),
                "the start reads 16 through the identity of the change before it, and the"
                        + " first change is read against the start");
    }

    /** The estimate of how long a source plays uses the prescaler and the
     *  count that the timer keeps. The drum of four rows at 200 x 200 plays
     *  for four frames at 50 Hz, also where the start sets neither (SPEC.md
     *  6.4). */
    @Test
    void theReckoningReadsTheRateTheTimerKeeps() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("rows 2 to 3: Timer A runs on R8 from row 1, and 2 of them set it"
                + RECKONED), Check.writing(of(on(Tunes.bend(Prescaler.BY_200, 200)),
                bare(DRUM, resets(true, true)), sets, sets, Tunes.EMPTY, Tunes.EMPTY,
                sets)));
    }

    /** A start of {@code source} on Timer A with the fields of {@code
     *  change}, and with the target that the timer keeps. */
    private static Row follows(Source source, Change change) {
        return on(new Start(Lists.source(source), Optional.empty(), false, change));
    }

    /** A start of {@code source} on {@code target} on Timer A, with both
     *  resets and with the other fields that the timer keeps. */
    private static Row follows(Source source, Target target) {
        return on(new Start(Lists.source(source), Optional.of(target), false,
                resets(true, true)));
    }

    /**
     * After the wrap a row that leaves a field out has the value that a later
     * row of the loop has set. The rows of the loop are therefore checked
     * again, with the values kept across the wrap. An error there has the row
     * of the tune and "after the wrap" (SPEC.md 1.11, 1.12).
     */
    @Test
    void theRowsOfTheLoopAreCheckedWithTheValuesKeptAcrossTheWrap() {
        Source low = Tunes.repeating("low", List.of(3, 0), 0);
        Source pair = new Source("pair", Tunes.repeating(
                List.of(List.of(1, 2), List.of(3, 4)), 0));
        Transformation four = transformation("four", key -> 5 * key, 4);
        Row started = bare(SQUARE, Tunes.retune(Prescaler.BY_200, 100, true, true));
        List<Row> rate = List.of(
                bare(SQUARE, Tunes.retune(Prescaler.BY_200, 1, true, true)),
                on(change(Optional.empty(), OptionalInt.of(1), Map.of(), Optional.empty(),
                        false, false)),
                on(Tunes.bend(Prescaler.BY_4, 100)));
        // the last row sets the prescaler back, so row 1 has 200 in the loop too
        List<Row> back = new ArrayList<>(rate);
        back.add(on(change(Optional.of(Prescaler.BY_200), OptionalInt.empty(), Map.of(),
                Optional.empty(), false, false)));
        List<Row> width = List.of(started, follows(SQUARE, resets(true, true)),
                follows(pair, new YMXS.SetTone(YMXS.Voice.A, false)));
        List<Row> key = List.of(started, follows(SQUARE, resets(true, true)),
                follows(low, change(Optional.empty(), OptionalInt.empty(),
                        Lists.through(Register.R8, four), Optional.empty(), true, true)));
        List<Row> change = List.of(started, follows(SQUARE, resets(true, true)),
                on(Tunes.remap(Lists.through(Register.R9, four))),
                follows(low, Tunes.setting(Register.R9)),
                on(Tunes.remap(Map.of(Register.R9, Tunes.IDENTITY))));
        String fast = "row 1, after the wrap: Timer A: a rate of 614400 ticks a second: a"
                + " 68000 at 8 MHz enters an interrupt and leaves it in 64 cycles, so 125000 a"
                + " second is every cycle it has";
        assertEquals(List.of(fast), Check.of(looping(rate)), "the rate of a change");
        assertEquals(List.of("row 1, after the wrap: Timer A: a source of 1 values a row on"
                + " setToneA, which reads 2"), Check.of(looping(width)), "the target of a start");
        assertEquals(List.of("row 1, after the wrap: Timer A: a source on setR8 whose row 0 is"
                + " 15, and a key is 0 to 3"), Check.of(looping(key)), "the mapping of a start");
        assertEquals(List.of("row 2, after the wrap: Timer A: start of row 1: a source on"
                + " setR9 whose row 0 is 15, and a key is 0 to 3"), Check.of(looping(change)),
                "the start that a change is checked against");
        assertEquals(List.of(), Check.of(looping(back)), "a loop that sets the prescaler back");
        for (List<Row> rows : List.of(rate, width, key, change, back)) {
            assertEquals(List.of(), Check.of(Lists.tune("", "", "", 50, Tunes.once(rows))),
                    "a tune that plays once has no loop");
        }

        // a claim in the loop, which has a line about the owner after the others
        String owner = "the tune has Timer D after the last row, and the host before the"
                + " repeat row";
        assertEquals(List.of(fast, owner), Check.of(looping(List.of(rate.get(0), rate.get(1),
                claiming(rate.get(2), Set.of(Timer.D), Set.of())))), "a claim in the loop");
        // with an error in the first pass the loop is not checked
        Row loud = new Row(Map.of(Register.R8, 40), rate.get(2).operations(), Set.of(),
                Map.of(), Set.of(Timer.D), Set.of());
        assertEquals(List.of("row 2: R8 is 0 to 31, and this row sets it to 40", owner),
                Check.of(looping(List.of(rate.get(0), rate.get(1), loud))),
                "an error in the first pass");
    }

    /**
     * An effect that goes on across the wrap can break rule 1(a), 1(f) or 2 on
     * a row of the loop that the first pass reaches without it. The warning
     * has the row of the tune and "after the wrap" (SPEC.md 6.3 step 7).
     */
    @Test
    void theLoopIsReadOnceMoreForTheEffectsThatGoOnInIt() {
        Row late = starts(Register.R8, SQUARE, Prescaler.BY_200, 100, false);
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        // the change on the repeat row satisfies rule 1(d)
        Row change = counts(99);
        assertEquals(List.of("row 2, after the wrap: Timer A runs on R8, and this row sets it"),
                Check.writing(looping(List.of(Tunes.EMPTY, change, sets, late))), "rule 1(a)");
        assertEquals(List.of("rows 2 to 3, after the wrap: Timer A runs on R8 from row 4, and 2"
                        + " of them set it"),
                Check.writing(looping(List.of(Tunes.EMPTY, change, sets, sets, late))),
                "two rows of one effect");
        Source pair = new Source("pair", Tunes.repeating(
                List.of(List.of(1, 2), List.of(3, 4)), 0));
        Row sync = new Row(Map.of(), Map.of(), Set.of(Voice.A), Map.of(), Set.of(), Set.of());
        assertEquals(List.of("row 2, after the wrap: Timer A runs on R0, and this row syncs"
                        + " voice A: the frame leaves the sync to the effect"),
                Check.writing(looping(List.of(Tunes.EMPTY, change, sync, on(Lists.start(
                        new YMXS.SetTone(Voice.A, false), pair,
                        Tunes.retune(Prescaler.BY_200, 100, true, true), false, Map.of()))))),
                "rule 1(f)");
        YMXS.Operation start = late.operations().get(Timer.A);
        Row both = new Row(Map.of(), Map.of(Timer.A, change.operations().get(Timer.A), Timer.B,
                start), Set.of(), Map.of(), Set.of(), Set.of());
        Row stop = on(Timer.B, Tunes.STOP);
        assertEquals(List.of("row 1, after the wrap: Timer B starts on R8, where Timer A runs:"
                        + " rule 2 leaves the order of two timers writing one register to the"
                        + " writer"),
                Check.writing(looping(List.of(Tunes.EMPTY, both, stop, late))), "rule 2");

        // these have no warning, or no other one than in the first pass
        Row ends = new Row(Map.of(), Map.of(Timer.A, start, Timer.C, Tunes.STOP), Set.of(),
                Map.of(), Set.of(), Set.of());
        Row begins = new Row(Map.of(), Map.of(Timer.A, Tunes.STOP, Timer.C, start), Set.of(),
                Map.of(), Set.of(), Set.of());
        assertEquals(List.of(), Check.writing(looping(List.of(Tunes.EMPTY, ends, begins))),
                "the repeat row ends the effect on the other timer");
        assertEquals(List.of("row 2: Timer A runs on R8, and this row sets it"),
                Check.writing(looping(List.of(Tunes.EMPTY, late, sets, on(Tunes.STOP)))),
                "a row that breaks the rule in both passes");
        assertEquals(List.of("the tune repeats to row 1, and Timer A runs on R8 when its last"
                        + " row has played: the wrap resumes with the timer running from the"
                        + " pass before"),
                Check.writing(looping(List.of(Tunes.EMPTY, sets, late))),
                "an effect with a warning of rule 1(d)");
    }

    /** A tune with these rows, at 50 Hz, which plays once. */
    private static Tune once(Row... rows) {
        return Lists.tune("", "", "", 50, Tunes.once(List.of(rows)));
    }

    /** A start of {@code source} on Timer A with every field and both
     *  resets. */
    private static Row starts(Register register, Source source, Prescaler prescaler, int count,
                              boolean deferred) {
        return on(Lists.start(Tunes.setting(register), source,
                Tunes.retune(prescaler, count, true, true), deferred, Map.of()));
    }

    /** A change of the count alone. */
    private static Row counts(int count) {
        return on(change(Optional.empty(), OptionalInt.of(count), Map.of(), Optional.empty(),
                false, false));
    }

    /**
     * After a deferred start the effect before it has the earlier values up to
     * the switch, and the switch sets those of the start. The row of the
     * switch is an estimate, so the rate of a change is the highest one that
     * these values have (SPEC.md 1.11).
     */
    @Test
    void theRateOfAChangeAfterADeferredStartIsTheHighestOne() {
        Source wide = Tunes.repeating("long", java.util.Collections.nCopies(1000, 1), 0);
        Row stop = on(new YMXS.Stop());
        String fast = "Timer A: a rate of 614400 ticks a second: a 68000 at 8 MHz enters an"
                + " interrupt and leaves it in 64 cycles, so 125000 a second is every cycle it"
                + " has";
        Row first = starts(Register.R8, wide, Prescaler.BY_4, 100, false);
        Row second = starts(Register.R8, SQUARE, Prescaler.BY_200, 100, true);
        assertEquals(List.of("row 2: " + fast), Check.of(once(first, second, counts(1), stop)),
                "the prescaler of the running effect");
        assertEquals(List.of("row 2: " + fast), Check.of(once(
                starts(Register.R8, wide, Prescaler.BY_200, 100, false),
                starts(Register.R8, SQUARE, Prescaler.BY_4, 100, true), counts(1), stop)),
                "the prescaler that the timer keeps");
        Row faster = on(change(Optional.of(Prescaler.BY_4), OptionalInt.empty(), Map.of(),
                Optional.empty(), false, false));
        assertEquals(List.of("row 4: " + fast), Check.of(once(
                starts(Register.R8, wide, Prescaler.BY_200, 100, false),
                starts(Register.R8, SQUARE, Prescaler.BY_200, 1, true), counts(100),
                Tunes.EMPTY, faster, stop)), "the count that the switch sets");
        // each of these ends what the deferred start began
        Row again = starts(Register.R8, SQUARE, Prescaler.BY_200, 100, false);
        assertEquals(List.of(), Check.of(once(first, second, again, counts(1), stop)),
                "a start that is not deferred");
        assertEquals(List.of(), Check.of(once(first, second, stop, second, counts(1), stop)),
                "a stop, and a deferred start on an idle timer");
        assertEquals(List.of(), Check.of(once(claiming(first, Set.of(Timer.A), Set.of()),
                claiming(second, Set.of(), Set.of(Timer.A)),
                claiming(second, Set.of(Timer.A), Set.of()), counts(1), stop)), "a restore");
        // the deferred start of the last row can wait in the loop too
        assertEquals(List.of("row 1, after the wrap: " + fast), Check.of(looping(List.of(again,
                counts(1), on(Tunes.bend(Prescaler.BY_4, 100)), second))), "the loop");
    }

    /** Rule 4 is about the start row of an effect, which is the first row
     *  after the switch for a deferred start (SPEC.md 6.2(e)). */
    @Test
    void aDeferredCopyFromFrameIsCheckedAtTheSwitch() {
        Source wave = Tunes.repeating("wave", List.of(15, 0, 15, 0, 15, 0, 15, 0, 15, 0, 15, 0,
                15, 0, 15, 0), 0);
        Row[] rows = new Row[12];
        java.util.Arrays.fill(rows, Tunes.EMPTY);
        rows[0] = starts(Register.R9, wave, Prescaler.BY_200, 100, false);
        rows[1] = on(Lists.copying(Tunes.setting(Register.R8), Prescaler.BY_200, 100, true, true,
                true, Map.of(), new Cut(0, 0)));
        assertEquals(List.of("row 8: Timer A starts copy from frame on setR8 before a row sets"
                + " R8: its frame value is 0" + RECKONED), Check.writing(once(rows)));
        rows[3] = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of(), Check.writing(once(rows)), "a row before the switch sets R8");
    }

    /** The estimate for a deferred start uses the rate kept after the row of
     *  the start, and not after the switch (SPEC.md 6.4). */
    @Test
    void theReckoningOfADeferredStartReadsTheRateOfItsRow() {
        Row[] rows = new Row[12];
        java.util.Arrays.fill(rows, Tunes.EMPTY);
        rows[0] = starts(Register.R9, SQUARE, Prescaler.BY_200, 250, false);
        rows[1] = starts(Register.R8, Tunes.once("once", java.util.Collections.nCopies(20, 15)),
                Prescaler.BY_200, 250, true);
        rows[2] = counts(20);
        rows[9] = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("row 9: Timer A runs on R8, and this row sets it" + RECKONED),
                Check.writing(once(rows)));
    }

    /** A tune with these rows, at 50 Hz, which repeats to row 1. */
    private static Tune looping(List<Row> rows) {
        return Lists.tune("", "", "", 50, Tunes.repeating(rows, 1));
    }

    // ----------------------------------------------------- cuts, SPEC.md 3.7

    /** A start of {@code source} on setR8 on Timer A with {@code cut}, this
     *  prescaler and count, and both resets. */
    private static Row cut(Source source, Cut cut, Prescaler prescaler, int count) {
        return new Row(Map.of(), Map.of(Timer.A, Lists.starting(Tunes.setting(Register.R8), source, prescaler, count, true, true, false, Map.of(), cut)), Set.of(),
                Map.of(), Set.of(), Set.of());
    }

    /** A row that changes the cut on Timer A to rows {@code first} to
     *  {@code last}. */
    private static Row recuts(int first, int last) {
        return new Row(Map.of(), Map.of(Timer.A, Tunes.recut(new Cut(first, last))), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /** The first and last row of a cut are rows of the source, and the last
     *  is not before the first. Each error is a line, after those of the
     *  source and its mapping (SPEC.md 1.11, 1.12). */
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
        Source loud = Tunes.repeating("loud", List.of(40, 0), 0);
        assertEquals(List.of(
                "row 0: Timer A: a source on setR8 whose row 0 is 40, and the target is 0 to 31",
                "row 0: Timer A: the source has 2 rows and the cut ends at row 2"),
                Check.of(of(cut(loud, new Cut(0, 2), Prescaler.BY_4, 100))),
                "the lines of the cut follow those of the source");
    }

    /** A source without rows has only the error of its table. Its cut would
     *  be rows 0 to -1, and is not checked (SPEC.md 1.12). */
    @Test
    void aCutOfASourceOfNoRowsIsLeftToTheErrorOfItsTable() {
        Source none = Tunes.once("none", List.of());
        assertEquals(new Cut(0, -1), Tunes.whole(none));
        assertEquals(List.of("row 0: Timer A: the source has no rows: a clock reads one"),
                Check.of(of(cut(none, Tunes.whole(none), Prescaler.BY_4, 100))));
    }

    /** A change of the cut must fit the source of every start on its timer,
     *  at any row. Each source is checked once, in the order of the first
     *  starts, and the line has the row of that start. A last row before the
     *  first is one line, before the others (SPEC.md 1.11, 1.12). */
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
        assertEquals(List.of(
                "row 0: Timer A: a cut of rows -5 to -3: a cut begins at row 0 or after it",
                "row 1: Timer A: a cut of rows -1 to -2: a cut begins at row 0 or after it",
                "row 1: Timer A: a cut of rows -1 to -2: a cut ends at or after the row it"
                        + " begins at"),
                Check.of(of(recuts(-5, -3), recuts(-1, -2))),
                "a cut below row 0, which JSON reads as a run of empty cells");
    }

    /** An effect keeps running, and a pending start stays pending, when the
     *  cut changes (SPEC.md 6.3 step 2(c)). */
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

    /** Rule 1(d): with only a change of the cut at the repeat row, the effect
     *  of the last pass goes on (SPEC.md 6.3 step 5). */
    @Test
    void aRecutAtTheRepeatRowLeavesTheWrapToTheRule() {
        assertEquals(List.of("the tune repeats to row 1, and Timer A runs on R8 when its"
                + " last row has played: the wrap resumes with the timer running from the"
                + " pass before"),
                Check.writing(Lists.tune("", "", "", 50, Tunes.repeating(List.of(starts(SQUARE, true), recuts(1, 1)), 1))));
    }

    /** The estimate of how long a source plays uses the cut of its start. The
     *  drum of four rows at 200 x 200 plays for four frames at 50 Hz, and for
     *  two with a cut of rows 0 to 1. A later change of the cut does not
     *  change the estimate (SPEC.md 6.4). */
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

    /** A start of copy from frame on {@code target} on Timer A with
     *  {@code mapping} and {@code cut}, at 4 and 100 and with both resets. */
    private static Row copies(Target target, Map<Register, Integer> mapping, Cut cut) {
        return new Row(Map.of(), Map.of(Timer.A, Lists.copying(target, Prescaler.BY_4, 100,
                true, true, false, mapping, cut)), Set.of(), Map.of(), Set.of(), Set.of());
    }

    /** Copy from frame on setR8 with the identity and a cut of row 0. */
    private static final Row COPIES = copies(Tunes.setting(Register.R8), Map.of(),
            new Cut(0, 0));

    /** Copy from frame is a source of one row that repeats to row 0. It is
     *  not in the list of the tune, and a file has it as source 0 (SPEC.md
     *  1.9, 3.8.2, 7.4). */
    @Test
    void copyFromFrameIsOutsideTheSourcesOfTheTune() {
        Tune tune = of(Tunes.row(Map.of(Register.R8, 12)), COPIES, starts(SQUARE, true));
        assertEquals(List.of(SQUARE), tune.sources());
        Start copy = assertInstanceOf(Start.class,
                Tunes.rows(tune).get(1).operations().get(Timer.A));
        assertEquals(0, copy.source());
        assertEquals(1, assertInstanceOf(Start.class,
                Tunes.rows(tune).get(2).operations().get(Timer.A)).source());
        assertEquals(1, Tunes.size(tune, copy.source()));
        assertEquals(new Cut(0, 0), Tunes.cut(tune, new Start(0, copy.target(), false,
                Tunes.retune(Prescaler.BY_4, 100, true, true))));
        assertTrue(Tunes.repeats(tune, copy.source()));
        assertEquals(List.of(), Check.of(tune));
    }

    /** With copy from frame the rows set the registers that the effect runs
     *  on. Rule 1 allows that, at every row and at the repeat (rule 1(e)). */
    @Test
    void theRowsSetTheRegistersCopyFromFrameRunsOn() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of(), Check.writing(of(sets, COPIES, sets, sets)));
        assertEquals(List.of("rows 2 to 3: Timer A runs on R8 from row 1, and 2 of them set it",
                "the tune repeats to row 0, and Timer A runs on R8 when its last row has played:"
                        + " the wrap resumes with the timer running from the pass before"),
                Check.writing(of(sets, starts(SQUARE, true), sets, sets)), "a source on R8");
    }

    /** Rule 4: before copy from frame starts, or in the same row, the rows
     *  must set each register of its target. The lines are in the order of
     *  the target (SPEC.md 6.3 step 2(a)). */
    @Test
    void aStartOfCopyFromFrameBeforeARowSetsItsRegisterIsSaid() {
        Row voice = copies(Tunes.target(17), Map.of(), new Cut(0, 0));
        Row both = new Row(Map.of(Register.R0, 200), voice.operations(), Set.of(), Map.of(), Set.of(), Set.of());
        String before = "row 0: Timer A starts copy from frame on setVoiceA before a row sets ";
        assertEquals(List.of(before + "R1: its frame value is 0",
                before + "R8: its frame value is 0"), Check.writing(of(both)),
                "the start row sets R0");
        assertEquals(List.of(),
                Check.writing(of(Tunes.row(Map.of(Register.R1, 1, Register.R8, 15)), both)),
                "a row before sets R1 and R8");
        Row unplaced = new Row(Map.of(), Map.of(Timer.A, Lists.copying(Tunes.setting(Register.R8), Prescaler.BY_4, 100, true, false, false, Map.of(), new Cut(0, 0))), Set.of(), Map.of(), Set.of(), Set.of());
        assertEquals(List.of("row 0: Timer A starts copy from frame on setR8 before a row"
                + " sets R8: its frame value is 0"), Check.writing(of(unplaced)));
    }

    /** With a transformation the value that a row sets is a key. A key past
     *  the last one, and an entry that is too large for the register, are
     *  errors of the start and of a change of the mapping, at the row that
     *  sets the value. A value that does not fit its register is only an
     *  error of its row (SPEC.md 1.11, 3.8.4). */
    @Test
    void aFrameValueThroughATransformationIsAKey() {
        Transformation half = new Transformation("half",
                List.of(0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 40));
        Row copies = copies(Tunes.setting(Register.R8), Lists.through(Register.R8, half),
                new Cut(0, 0));
        Tune tune = of(Tunes.row(Map.of(Register.R8, 20)), copies,
                Tunes.row(Map.of(Register.R8, 15)), Tunes.row(Map.of(Register.R8, 40)));
        assertEquals(List.of(
                "row 1: Timer A: row 0 sets R8 to 20, which copy from frame on setR8 reads, and a"
                        + " key is 0 to 15",
                "row 1: Timer A: row 2 sets R8 to 15, which maps to 40 on setR8, and the target"
                        + " is 0 to 31",
                "row 3: R8 is 0 to 31, and this row sets it to 40"), Check.of(tune));
        Tune remapped = of(Tunes.row(Map.of(Register.R8, 20)), COPIES,
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.through(Register.R8, half))), Set.of(), Map.of(), Set.of(), Set.of()));
        assertEquals(List.of("row 2: Timer A: start of row 1: row 0 sets R8 to 20, which copy"
                + " from frame on setR8 reads, and a key is 0 to 15"), Check.of(remapped));
    }

    /** Copy from frame has only row 0, so a cut with another row is an error,
     *  for a start and for a change (SPEC.md 1.11, 3.8.4). */
    @Test
    void theCutOfCopyFromFrameIsRow0() {
        Row sets = Tunes.row(Map.of(Register.R8, 12));
        assertEquals(List.of("row 1: Timer A: the source has 1 rows and the cut ends at row 1"),
                Check.of(of(sets, copies(Tunes.setting(Register.R8), Map.of(),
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

    /** Rule 1(f): a row should not sync a voice while an effect runs on the
     *  period of that voice. This includes copy from frame, a target with
     *  {@code sync} set, and the row that starts the effect. A sync of
     *  another voice is allowed (SPEC.md 3.9.3). */
    @Test
    void aSyncOfAVoiceAnEffectRunsOnIsLeftToTheEffect() {
        Row sets = Tunes.row(Map.of(Register.R0, 100, Register.R1, 1));
        Row tone = copies(Tunes.target(14), Map.of(), new Cut(0, 0));
        Row syncA = new Row(Map.of(), Map.of(), Set.of(Voice.A), Map.of(), Set.of(), Set.of());
        Row syncB = new Row(Map.of(), Map.of(), Set.of(Voice.B), Map.of(), Set.of(), Set.of());
        String left = ", and this row syncs voice A: the frame leaves the sync to the effect";
        assertEquals(List.of("row 2: Timer A runs on R0" + left),
                Check.writing(of(sets, tone, syncA, syncB)), "copy from frame on setToneA");
        Row both = new Row(Map.of(), tone.operations(), Set.of(Voice.A), Map.of(), Set.of(), Set.of());
        assertEquals(List.of("row 1: Timer A runs on R0" + left),
                Check.writing(of(sets, both)), "the row that starts the effect");
        assertEquals(List.of(), Check.writing(of(sets, syncA, syncB)), "no effect on voice A");
        Row sync = copies(Tunes.target(25), Map.of(), new Cut(0, 0));
        assertEquals(List.of("row 2: Timer A runs on R0" + left),
                Check.writing(of(sets, sync, syncA)), "copy from frame on syncToneA");
        Row voice = copies(Tunes.target(28), Map.of(), new Cut(0, 0));
        Row loud = Tunes.row(Map.of(Register.R0, 100, Register.R1, 1, Register.R8, 15));
        assertEquals(List.of("row 2: Timer A runs on R0" + left),
                Check.writing(of(loud, voice, syncA, syncB)), "copy from frame on syncVoiceA");
        Source notes = new Source("notes", Tunes.repeating(List.of(List.of(100, 1, 15),
                List.of(90, 1, 12)), 0));
        Row plays = new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.target(28), notes,
                Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(),
                Map.of(), Set.of(), Set.of());
        Row level = new Row(Map.of(Register.R8, 15), Map.of(), Set.of(Voice.A), Map.of(), Set.of(), Set.of());
        assertEquals(List.of("row 2: Timer A runs on R0" + left,
                        "row 2: Timer A runs on R0, and this row sets it"),
                Check.writing(of(sets, plays, level, new Row(Map.of(), Map.of(Timer.A,
                        Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()))),
                "a source on syncVoiceA, which writes R8 as setVoiceA does");
    }

    /** A sync length is 1 to 16. Another value is an error of the row that
     *  sets it, after the errors of its timers, in the order of the voices.
     *  The rows after it keep that length and have no error. A row can set a
     *  length without a sync (SPEC.md 1.6, 1.11, 1.12). */
    @Test
    void aSyncLengthIsOneToSixteenSteps() {
        Row top = new Row(Map.of(), Map.of(), Set.of(Voice.A),
                Map.of(Voice.A, 16, Voice.B, 1, Voice.C, 2), Set.of(), Set.of());
        assertEquals(List.of(), Check.of(of(top)), "1, 2 and 16 steps");
        assertEquals(List.of(), Check.writing(of(top, Tunes.EMPTY)),
                "a sync length of a voice the row leaves alone");
        assertEquals(5, Tunes.steps(Tunes.EMPTY, Voice.B, 5), "a voice left out keeps 5");
        assertEquals(16, Tunes.steps(top, Voice.A, 5), "a voice the row sets");
        Row wrong = new Row(Map.of(Register.R8, 99), Map.of(Timer.A, Tunes.bend(
                Prescaler.BY_4, 400)), Set.of(), Map.of(Voice.C, 0, Voice.A, 17), Set.of(), Set.of());
        assertEquals(List.of(
                "row 0: R8 is 0 to 31, and this row sets it to 99",
                "row 0: Timer A: a count of 400: a timer's data register is a byte, 0 to"
                        + " 255, and 0 counts 256",
                "row 0: a sync length of 17 for voice A: a sync is 1 to 16 steps",
                "row 0: a sync length of 0 for voice C: a sync is 1 to 16 steps"),
                Check.of(of(wrong)));
        Row synced = new Row(Map.of(), Map.of(), Set.of(Voice.A), Map.of(), Set.of(), Set.of());
        assertEquals(List.of("row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps"),
                Check.of(of(Tunes.EMPTY, new Row(Map.of(), Map.of(), Set.of(),
                        Map.of(Voice.A, 17), Set.of(), Set.of()), synced, Tunes.EMPTY)),
                "the row that sets the length, and none of the rows that keep it");
    }

    /** The targets with {@code sync} set are {@code syncToneA} to
     *  {@code syncToneC}, 25 to 27, and {@code syncVoiceA} to
     *  {@code syncVoiceC}, 28 to 30. Each writes the same registers as the
     *  target with {@code sync} clear (SPEC.md 3.1.1, 3.1.2). */
    @Test
    void theTargetsOfASyncAre25To30() {
        for (Voice voice : Voice.values()) {
            Target tone = Tunes.target(25 + voice.ordinal());
            assertEquals(new SetTone(voice, true), tone);
            assertEquals("syncTone" + voice, Tunes.name(tone));
            assertEquals(25 + voice.ordinal(), Tunes.number(tone));
            assertEquals(Tunes.registers(new SetTone(voice, false)), Tunes.registers(tone));
            Target sync = Tunes.target(28 + voice.ordinal());
            assertEquals(new SetVoice(voice, true), sync);
            assertEquals("syncVoice" + voice, Tunes.name(sync));
            assertEquals(28 + voice.ordinal(), Tunes.number(sync));
            assertEquals(Tunes.registers(new SetVoice(voice, false)), Tunes.registers(sync));
            assertEquals(3, Tunes.columns(sync), "a voice target reads three values a row");
        }
        assertEquals("no target 35: a tune reaches 0 to 34", String.valueOf(assertThrows(
                IllegalArgumentException.class, () -> Tunes.target(35)).getMessage()));
        assertEquals("no target -1: a tune reaches 0 to 34", String.valueOf(assertThrows(
                IllegalArgumentException.class, () -> Tunes.target(-1)).getMessage()));
    }

    // ------------------------------------- claims and restores, SPEC.md 1.10

    /** {@code row} with these claims and restores. */
    private static Row claiming(Row row, Set<Timer> claims, Set<Timer> restores) {
        return new Row(row.registers(), row.operations(), row.syncs(), row.syncSteps(),
                claims, restores);
    }

    private static Row on(Timer timer, YMXS.Operation operation, Set<Timer> claims,
            Set<Timer> restores) {
        return new Row(Map.of(), Map.of(timer, operation), Set.of(), Map.of(), claims,
                restores);
    }

    private static final Change SLOWER = Tunes.bend(Prescaler.BY_4, 90);

    /** The timers of a tune are those with a start and those that a row
     *  claims or restores. The latter are the explicit ones. A timer with
     *  only changes is neither (SPEC.md 1.10). */
    @Test
    void aTimerSomeRowClaimsOrRestoresIsExplicit() {
        Tune tune = of(starts(SQUARE, true), on(Timer.B, SLOWER, Set.of(), Set.of()),
                claiming(Tunes.EMPTY, Set.of(Timer.D), Set.of()),
                claiming(Tunes.EMPTY, Set.of(), Set.of(Timer.D)));
        assertEquals(Set.of(Timer.A, Timer.D), Tunes.timers(tune));
        assertEquals(Set.of(Timer.D), Tunes.explicit(tune));
        assertEquals(List.of(), Check.of(tune));
        assertEquals(List.of(), Check.writing(tune));
    }

    /** A start, a change or a stop on an explicit timer is an error while the
     *  host has the timer. With a claim and a restore in the row of the start
     *  there is no error (SPEC.md 1.11). */
    @Test
    void anOperationOnATimerTheHostHasIsAnError() {
        Row start = on(Timer.C, Lists.start(Tunes.setting(Register.R8), SQUARE,
                Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of()), Set.of(),
                Set.of());
        Tune tune = of(start, claiming(start, Set.of(Timer.C), Set.of(Timer.C)),
                on(Timer.C, SLOWER, Set.of(), Set.of()),
                on(Timer.C, Tunes.STOP, Set.of(), Set.of()));
        assertEquals(List.of(
                "row 0: Timer C: a start on a timer the host has",
                "row 2: Timer C: a change on a timer the host has",
                "row 3: Timer C: a stop on a timer the host has"),
                Check.of(tune));
    }

    /** The errors of claims, operations and restores come after those of the
     *  sync lengths of the row, for one timer at a time, A to D. Those of the
     *  repeat come after the last row (SPEC.md 1.12). */
    @Test
    void theErrorsOfClaimsComeAfterTheSyncLengthsOfTheRow() {
        Row wrong = new Row(Map.of(Register.R8, 99), Map.of(Timer.C, Tunes.bend(
                Prescaler.BY_4, 400), Timer.D, Tunes.STOP), Set.of(), Map.of(Voice.A, 17),
                Set.of(Timer.C), Set.of(Timer.D));
        Tune tune = of(claiming(Tunes.EMPTY, Set.of(Timer.C), Set.of()), wrong);
        assertEquals(List.of(
                "row 1: R8 is 0 to 31, and this row sets it to 99",
                "row 1: Timer C: a count of 400: a timer's data register is a byte, 0 to"
                        + " 255, and 0 counts 256",
                "row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps",
                "row 1: Timer C: a claim of a timer the tune has already",
                "row 1: Timer D: a stop on a timer the host has",
                "row 1: Timer D: a restore of a timer the host has already",
                "the tune has Timer C after the last row, and the host before the repeat"
                        + " row"),
                Check.of(tune));
    }

    /** At the repeat, the tune or the host must have a timer both after the
     *  last row and before the repeat row. A tune that plays once can end
     *  with either (SPEC.md 1.10, 1.11). */
    @Test
    void theWrapReadsTheTimersAsTheRepeatRowFindsThem() {
        List<Row> claimed = List.of(claiming(Tunes.EMPTY, Set.of(Timer.C), Set.of()),
                Tunes.EMPTY);
        assertEquals(List.of("the tune has Timer C after the last row, and the host before"
                + " the repeat row"), Check.of(Lists.tune(50, Tunes.repeating(claimed, 0))));
        assertEquals(List.of(), Check.of(Lists.tune(50, Tunes.repeating(claimed, 1))));
        assertEquals(List.of(), Check.of(Lists.tune(50, Tunes.once(claimed))));
        List<Row> restored = List.of(claiming(Tunes.EMPTY, Set.of(Timer.C), Set.of()),
                claiming(Tunes.EMPTY, Set.of(), Set.of(Timer.C)));
        assertEquals(List.of(), Check.of(Lists.tune(50, Tunes.repeating(restored, 0))));
        assertEquals(List.of("the host has Timer C after the last row, and the tune before"
                + " the repeat row"), Check.of(Lists.tune(50, Tunes.repeating(restored, 1))));
        assertEquals(List.of(), Check.of(Lists.tune(50, Tunes.repeating(List.of(
                claiming(Tunes.EMPTY, Set.of(Timer.C), Set.of()),
                claiming(Tunes.EMPTY, Set.of(), Set.of(Timer.C)),
                claiming(Tunes.EMPTY, Set.of(Timer.C), Set.of())), 1))),
                "a claim at the last row, and a restore at the repeat row");
    }

    /** With a claim, a start and a restore in one row the effect runs only
     *  within that frame. Rule 1 therefore applies to that row alone (SPEC.md
     *  4.7, 6.2). */
    @Test
    void aRestoreEndsTheEffectAfterTheRegistersOfItsRow() {
        Row start = claiming(starts(SQUARE, true), Set.of(Timer.A), Set.of());
        assertEquals(List.of("row 1: Timer A runs on R8, and this row sets it"),
                Check.writing(of(start, claiming(Tunes.row(Map.of(Register.R8, 12)),
                        Set.of(), Set.of(Timer.A)), Tunes.row(Map.of(Register.R8, 12)))));
        Tune once = of(claiming(starts(SQUARE, true), Set.of(Timer.A), Set.of(Timer.A)),
                Tunes.row(Map.of(Register.R8, 12)));
        assertEquals(List.of(), Check.of(once));
        assertEquals(List.of(), Check.writing(once), "the effect has ended by row 1");
    }

    @Test
    void aRestoreDiscardsThePendingStart() {
        Tune tune = of(claiming(slow(Register.R8, SQUARE, false), Set.of(Timer.A), Set.of()),
                deferring(Register.R9, DRUM),
                claiming(Tunes.EMPTY, Set.of(), Set.of(Timer.A)),
                Tunes.row(Map.of(Register.R9, 12)));
        assertEquals(List.of(), Check.of(tune));
        assertEquals(List.of(), Check.writing(tune), "the drum never begins");
    }

    /** A stop after a restore, and before the next start, breaks rule 3
     *  (SPEC.md 6, rule 3(c)). */
    @Test
    void aStopAfterARestoreIsSaid() {
        Tune tune = of(claiming(starts(SQUARE, true), Set.of(Timer.A), Set.of()),
                claiming(Tunes.EMPTY, Set.of(), Set.of(Timer.A)),
                on(Timer.A, Tunes.STOP, Set.of(Timer.A), Set.of(Timer.A)));
        assertEquals(List.of(), Check.of(tune));
        assertEquals(List.of("row 2: Timer A stops an effect this timer has not started"),
                Check.writing(tune));
    }

}
