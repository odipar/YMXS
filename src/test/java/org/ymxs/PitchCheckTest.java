package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Detune;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.PitchBuzzer;
import org.ymxs.YMXS.PitchTone;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Scale;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * Tests the errors and the warnings of {@link Check} for the pitch targets,
 * the scales and the detunes (SPEC.md 1.11, 1.12, 3.10, 6). The tunes and the
 * lines are those of {@code go/check/pitch_test.go}.
 */
final class PitchCheckTest {

    private static final Target TONE = new PitchTone(Voice.A);
    private static final Target BUZZER = new PitchBuzzer();

    /** The sources of each tune here, with their numbers. The triangle has
     *  levels 0 to 2 and the stairs 0 to 5. */
    private static final int TRIANGLE = 1;
    private static final int STAIRS = 2;
    private static final int SHAPES = 3;
    private static final List<Source> SOURCES = List.of(
            Tunes.repeating("triangle", List.of(0, 1, 2, 1), 0),
            Tunes.repeating("stairs", List.of(5, 4, 3, 2, 1, 0), 0),
            pairs(List.of(0, 8), List.of(1, 10)));

    /** The detunes of each tune here, with their numbers. */
    private static final int FLAT = 1;
    private static final int WIDE = 2;
    private static final int DOWN = 3;
    private static final int LOW = 4;
    private static final List<Detune> DETUNES = List.of(
            new Detune("flat", List.of(0, 0, 0)),
            new Detune("wide", List.of(0, 20, 40)),
            new Detune("down", List.of(0, -1, -2, -3, -4, -5)),
            new Detune("low", List.of(-250, -250, -250, -250, -250, -250)));

    private static final Optional<Scale> TONES = Optional.of(new Scale(250_478_592, 512));
    private static final Optional<Scale> BUZZES = Optional.of(new Scale(15_654_912, 512));

    /** The end of a line about an entry. */
    private static final String SCALE = " of the scale, and a scale has entries 0 to 16383";

    /** A source with a level and a shape in each row. */
    @SafeVarargs
    private static Source pairs(List<Integer>... rows) {
        return new Source("shapes", Tunes.repeating(List.of(rows), 0));
    }

    /** A tune with both scales, and with the sources and the detunes above. */
    private static Tune tune(Table<Row> table) {
        return tune(SOURCES, table);
    }

    private static Tune tune(List<Source> sources, Table<Row> table) {
        return new Tune("", "", "", 50, sources, List.of(), table, "", "", TONES, BUZZES,
                DETUNES);
    }

    /** Each operation on Timer A in one row, in a tune that repeats to row
     *  0. */
    private static Tune plays(Operation... operations) {
        return tune(Tunes.repeating(Stream.of(operations).map(PitchCheckTest::on).toList(), 0));
    }

    private static Row on(Operation operation) {
        return on(Timer.A, operation);
    }

    private static Row on(Timer timer, Operation operation) {
        return new Row(Map.of(), Map.of(timer, operation), Set.of(), Map.of(), Set.of(),
                Set.of());
    }

    private static Change change(OptionalInt note, OptionalInt detune) {
        return new Change(Optional.empty(), OptionalInt.empty(), Map.of(), Optional.empty(),
                note, detune, false, false);
    }

    private static Change note(int note) {
        return change(OptionalInt.of(note), OptionalInt.empty());
    }

    private static Change detune(int detune) {
        return change(OptionalInt.empty(), OptionalInt.of(detune));
    }

    private static Change both(int note, int detune) {
        return change(OptionalInt.of(note), OptionalInt.of(detune));
    }

    /** A start at 819 ticks a second with both resets, and with the note and
     *  the detune of {@code change}. */
    private static Start start(int source, Target target, Change change) {
        return new Start(source, Optional.of(target), false, new Change(
                Optional.of(Prescaler.BY_50), OptionalInt.of(60), Map.of(), Optional.empty(),
                change.note(), change.detune(), true, true));
    }

    private static Start start(int source, int note, int detune) {
        return start(source, TONE, both(note, detune));
    }

    private static Start deferred(int source, int note, int detune) {
        Start start = start(source, note, detune);
        return new Start(start.source(), start.target(), true, start.change());
    }

    /** The errors of the tune, which must be {@code lines}. */
    private static void reports(String named, Tune tune, String... lines) {
        assertEquals(List.of(lines), Check.of(tune), named);
    }

    // --------------------------------------------- the scales and the detunes

    /** A scale has a period and an octave in their ranges, also where no
     *  start uses it. The highest period of a tone scale has entry 0 at 4,095,
     *  the most of the two registers (SPEC.md 3.10.2). */
    @Test
    void aScaleHasAPeriodAndAnOctaveInRange() {
        String octave = " entries: it has 128, 256, 512, 1024, 2048, 4096, 8192 or 16384";
        reports("both scales", scales(new Scale(0, 768), new Scale(-1, 0)),
                "tone scale: a period of 0 for entry 0: a tone scale has 1 to 268402687, which"
                        + " is 65536 times the period",
                "tone scale: an octave of 768" + octave,
                "buzzer scale: a period of -1 for entry 0: a buzzer scale has 1 to 2147483647,"
                        + " which is 65536 times the period",
                "buzzer scale: an octave of 0" + octave);
        reports("a tone scale above the registers",
                scales(new Scale(268_402_688, 32_768), new Scale(1, 64)),
                "tone scale: a period of 268402688 for entry 0: a tone scale has 1 to"
                        + " 268402687, which is 65536 times the period",
                "tone scale: an octave of 32768" + octave,
                "buzzer scale: an octave of 64" + octave);
        for (int entries = 128; entries <= 16_384; entries *= 2) {
            reports("an octave of " + entries, scales(new Scale(268_402_687, entries),
                    new Scale(Integer.MAX_VALUE, entries)));
        }
        assertEquals(4_095, Tunes.periods(new Scale(268_402_687, 128), 1)[0]);
        assertEquals(4_096, Tunes.periods(new Scale(268_402_688, 128), 1)[0]);
        assertEquals(32_768, Tunes.periods(new Scale(Integer.MAX_VALUE, 128), 1)[0]);
    }

    private static Tune scales(Scale tone, Scale buzzer) {
        return new Tune("", "", "", 50, List.of(), List.of(), Tunes.once(List.of(Tunes.EMPTY)),
                "", "", Optional.of(tone), Optional.of(buzzer), List.of());
    }

    /** The scales come after the table of the tune, and the detunes after the
     *  transformations and before the rows (SPEC.md 1.12). A detune has 1 to
     *  16 entries, with any number in each. */
    @Test
    void theScalesAndTheDetunesComeBeforeTheRows() {
        Tune tune = new Tune("", "", "", 0, List.of(),
                List.of(new Transformation("short", List.of())),
                Tunes.repeating(List.of(Tunes.row(Map.of(Register.R1, 16))), 1), "", "",
                Optional.of(new Scale(0, 128)), Optional.of(new Scale(0, 128)),
                List.of(new Detune("lo\nng", Collections.nCopies(17, 0)),
                        new Detune("one", List.of(Integer.MIN_VALUE)),
                        new Detune("all", Collections.nCopies(16, Integer.MAX_VALUE)),
                        new Detune("no\rne", List.of())));
        reports("the order", tune,
                "a rate of 0: a player is called at least once a second",
                "the tune has 1 rows and repeats to row 1",
                "tone scale: a period of 0 for entry 0: a tone scale has 1 to 268402687, which"
                        + " is 65536 times the period",
                "buzzer scale: a period of 0 for entry 0: a buzzer scale has 1 to 2147483647,"
                        + " which is 65536 times the period",
                "transformation 1, short: the transformation has 0 entries, and a"
                        + " transformation has 1 to 256",
                "detune 1, lo\\nng: the detune has 17 entries, and a detune has 1 to 16",
                "detune 4, no\\rne: the detune has 0 entries, and a detune has 1 to 16",
                "row 0: R1 is 0 to 15, and this row sets it to 16");
        assertEquals(List.of("the detune has 0 entries, and a detune has 1 to 16"),
                Check.of(new Detune("none", List.of())), "a detune alone");
    }

    // ------------------------------------------------------------- the starts

    /** A start on a pitch target needs a note, a detune and a scale, and a
     *  source with levels (SPEC.md 1.12, per timer, step 1). A start on
     *  another target needs none of them. */
    @Test
    void aStartOnAPitchTargetNeedsANoteADetuneAndAScale() {
        Change keeps = new Change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.empty(), true, true);
        Row row = new Row(Map.of(), Map.of(
                Timer.A, new Start(Tunes.FRAME, Optional.of(TONE), false, keeps),
                Timer.B, new Start(9, Optional.of(BUZZER), false, keeps),
                Timer.C, start(TRIANGLE, Tunes.setting(Register.R8), keeps)),
                Set.of(), Map.of(), Set.of(), Set.of());
        reports("no fields", new Tune("", "", "", 50, SOURCES, List.of(),
                Tunes.repeating(List.of(row), 0)),
                "row 0: Timer A: a start of no prescaler, and this timer keeps none",
                "row 0: Timer A: a start of no count, and this timer keeps none",
                "row 0: Timer A: a start of no note, and this timer keeps none",
                "row 0: Timer A: a start of no detune, and this timer keeps none",
                "row 0: Timer A: a start on pitchToneA, and the tune has no tone scale",
                "row 0: Timer A: copy from frame on pitchToneA, which reads levels and not the"
                        + " values of a frame",
                "row 0: Timer B: a start of source 9, and the tune has 3",
                "row 0: Timer B: a start of no prescaler, and this timer keeps none",
                "row 0: Timer B: a start of no count, and this timer keeps none",
                "row 0: Timer B: a start of no note, and this timer keeps none",
                "row 0: Timer B: a start of no detune, and this timer keeps none",
                "row 0: Timer B: a start on pitchBuzzer, and the tune has no buzzer scale");
        reports("the values of an earlier row", plays(both(100, WIDE), start(TRIANGLE, TONE,
                keeps), Tunes.STOP, start(SHAPES, BUZZER, keeps)));
        reports("copy from frame has no other line", plays(new Start(Tunes.FRAME,
                Optional.of(TONE), false, new Change(Optional.of(Prescaler.BY_50),
                        OptionalInt.of(60), Map.of(), Optional.of(new Cut(3, 2)),
                        OptionalInt.of(0), OptionalInt.of(LOW), true, true)),
                both(1, LOW), cuts(new Cut(0, 9))),
                "row 0: Timer A: copy from frame on pitchToneA, which reads levels and not the"
                        + " values of a frame");
    }

    private static Change cuts(Cut cut) {
        return new Change(Optional.empty(), OptionalInt.empty(), Map.of(), Optional.of(cut),
                false, false);
    }

    /** The note and the detune that a row supplies come after its count and
     *  before the rate, on any target and on an idle timer (SPEC.md 1.12, per
     *  timer, steps 2 and 3). */
    @Test
    void theNoteAndTheDetuneOfARowAreInRange() {
        String count = ": a timer's data register is a byte, 0 to 255, and 0 counts 256";
        String note = ": a note is an entry of a scale, 0 to 16383";
        Row first = new Row(Map.of(), Map.of(
                Timer.A, rated(start(TRIANGLE, 16_384, 5), 256),
                Timer.B, rated(start(TRIANGLE, Tunes.setting(Register.R8), both(-1, 0)), 1),
                Timer.C, both(20_000, -1)), Set.of(), Map.of(), Set.of(), Set.of());
        reports("each supplied value", tune(Tunes.repeating(List.of(first,
                on(new Change(Optional.empty(), OptionalInt.of(1), Map.of(), Optional.empty(),
                        OptionalInt.of(16_383), OptionalInt.of(9), false, false)),
                on(start(TRIANGLE, TONE, change(OptionalInt.empty(), OptionalInt.of(FLAT))))),
                0)),
                "row 0: Timer A: a count of 256" + count,
                "row 0: Timer A: a note of 16384" + note,
                "row 0: Timer A: a detune of 5, and the tune has 4",
                "row 0: Timer B: a note of -1" + note,
                "row 0: Timer B: a detune of 0, and the tune has 4",
                "row 0: Timer B: a rate of 614400 ticks a second: a 68000 at 8 MHz enters an"
                        + " interrupt and leaves it in 64 cycles, so 125000 a second is every"
                        + " cycle it has",
                "row 0: Timer C: a note of 20000" + note,
                "row 0: Timer C: a detune of -1, and the tune has 4",
                "row 1: Timer A: a detune of 9, and the tune has 4",
                "row 1: Timer A: a rate of 614400 ticks a second: a 68000 at 8 MHz enters an"
                        + " interrupt and leaves it in 64 cycles, so 125000 a second is every"
                        + " cycle it has");
    }

    /** The start with prescaler 4 and this count. */
    private static Start rated(Start start, int count) {
        Change change = start.change();
        return new Start(start.source(), start.target(), start.deferred(), new Change(
                Optional.of(Prescaler.BY_4), OptionalInt.of(count), change.mapping(),
                change.cut(), change.note(), change.detune(), change.timerReset(),
                change.placeReset()));
    }

    /**
     * The values of a source on a pitch target, in the order of SPEC.md 1.12,
     * source checks: below 0, a level or a shape above 15, a level that the
     * detune does not have, and an entry outside the scale. A value has the
     * first of these lines alone. The entry of a level is reported once.
     */
    @Test
    void theLevelsOfASourceAreCheckedWithTheNoteAndTheDetune() {
        String at = "row 0: Timer A: ";
        String tone = at + "a source on pitchToneA whose row ";
        List<Source> wrong = List.of(
                Tunes.repeating("wrong", List.of(16, 5, -1, 2, 5, 1, 2), 0),
                pairs(List.of(16, 17), List.of(-1, 15), List.of(1, 16)),
                Tunes.once("empty", List.of()));
        reports("a tone", tune(wrong, Tunes.repeating(List.of(on(new Start(1, Optional.of(TONE),
                false, new Change(Optional.of(Prescaler.BY_50), OptionalInt.of(60), Map.of(),
                        Optional.of(new Cut(0, 7)), OptionalInt.of(16_370),
                        OptionalInt.of(WIDE), true, true)))), 0)),
                at + "row 2 is -1, and a register is 0 upward",
                tone + "0 is 16, and a level is 0 to 15",
                tone + "1 is 5, and the detune has levels 0 to 2",
                tone + "4 is 5, and the detune has levels 0 to 2",
                at + "level 2 of the source is entry 16410" + SCALE,
                at + "level 1 of the source is entry 16390" + SCALE,
                at + "the source has 7 rows and the cut ends at row 7");
        reports("the buzzer", tune(wrong, Tunes.repeating(List.of(on(start(2, BUZZER,
                both(5, DOWN))), on(start(2, BUZZER, both(200, LOW)))), 0)),
                at + "row 1 is -1, and a register is 0 upward",
                at + "a source on pitchBuzzer whose row 0 is 16, and a level is 0 to 15",
                at + "a source on pitchBuzzer whose row 0 is 17, and the target is 0 to 15",
                at + "a source on pitchBuzzer whose row 2 is 16, and the target is 0 to 15",
                "row 1: Timer A: row 1 is -1, and a register is 0 upward",
                "row 1: Timer A: a source on pitchBuzzer whose row 0 is 16, and a level is 0 to"
                        + " 15",
                "row 1: Timer A: a source on pitchBuzzer whose row 0 is 17, and the target is 0"
                        + " to 15",
                "row 1: Timer A: a source on pitchBuzzer whose row 2 is 16, and the target is 0"
                        + " to 15",
                "row 1: Timer A: level 1 of the source is entry -50" + SCALE);
        reports("another width, and no rows", tune(wrong, Tunes.repeating(List.of(
                on(start(1, BUZZER, both(0, LOW))), on(start(2, TONE, both(0, LOW))),
                on(start(3, TONE, both(0, LOW)))), 0)),
                at + "a source of 1 values a row on pitchBuzzer, which reads 2",
                at + "row 2 is -1, and a register is 0 upward",
                "row 1: Timer A: a source of 2 values a row on pitchToneA, which reads 1",
                "row 1: Timer A: row 1 is -1, and a register is 0 upward",
                "row 2: Timer A: the source has no rows: a clock reads one");
        reports("the largest entry of a detune", new Tune("", "", "", 50, SOURCES, List.of(),
                Tunes.repeating(List.of(on(start(TRIANGLE, 16_383, 1))), 0), "", "", TONES,
                BUZZES, List.of(new Detune("far", List.of(-16_383, Integer.MAX_VALUE,
                        Integer.MIN_VALUE)))),
                at + "level 1 of the source is entry 2147500030" + SCALE,
                at + "level 2 of the source is entry -2147467265" + SCALE);
    }

    /** A note or a detune with an error, and a detune with a wrong number of
     *  entries, are not used for the levels. */
    @Test
    void aNoteOrADetuneWithAnErrorIsReportedOnce() {
        String at = "row 0: Timer A: ";
        reports("a note", plays(start(STAIRS, -1, WIDE), note(-2)),
                at + "a note of -1: a note is an entry of a scale, 0 to 16383",
                at + "a source on pitchToneA whose row 0 is 5, and the detune has levels 0 to 2",
                at + "a source on pitchToneA whose row 1 is 4, and the detune has levels 0 to 2",
                at + "a source on pitchToneA whose row 2 is 3, and the detune has levels 0 to 2",
                "row 1: Timer A: a note of -2: a note is an entry of a scale, 0 to 16383");
        reports("a detune", plays(start(STAIRS, 0, 5), note(1), detune(-1)),
                at + "a detune of 5, and the tune has 4",
                "row 2: Timer A: a detune of -1, and the tune has 4");
        reports("a detune of 17 entries", new Tune("", "", "", 50, SOURCES, List.of(),
                Tunes.repeating(List.of(on(start(STAIRS, 0, 1)), on(detune(2))), 0), "", "",
                TONES, BUZZES, List.of(new Detune("long", Collections.nCopies(17, -1)),
                        new Detune("none", List.of()))),
                "detune 1, long: the detune has 17 entries, and a detune has 1 to 16",
                "detune 2, none: the detune has 0 entries, and a detune has 1 to 16");
    }

    /** A pitch target uses no mapping (SPEC.md 3.10.4), so its levels are no
     *  keys. The number of a part is checked as for any target. */
    @Test
    void theLevelsAreNotReadThroughAMapping() {
        Change through = Tunes.remap(Map.of(Register.R0, 1, Register.R1, 1));
        Start start = start(STAIRS, 100, DOWN);
        Change change = start.change();
        Start mapped = new Start(STAIRS, start.target(), false, new Change(change.prescaler(),
                change.count(), Map.of(Register.R0, 1), Optional.empty(), change.note(),
                change.detune(), true, true));
        Tune tune = new Tune("", "", "", 50, SOURCES,
                List.of(new Transformation("two", List.of(0, 99))),
                Tunes.repeating(List.of(on(mapped), on(through),
                        on(Tunes.remap(Map.of(Register.R1, 2)))), 0), "", "", TONES, BUZZES,
                DETUNES);
        reports("a mapping", tune,
                "row 2: Timer A: a mapping through transformation 2, and the tune has 1");
    }

    // ------------------------------------------------------------ the changes

    /** A change needs a field or a reset, and a note or a detune is one. */
    @Test
    void aNoteOrADetuneIsAFieldOfAChange() {
        Change none = change(OptionalInt.empty(), OptionalInt.empty());
        reports("no field", plays(none, note(1), detune(1)),
                "row 0: Timer A: a change of no field and no reset: a change sets one at least");
    }

    /** A change of the note or the detune is checked with the effect that runs,
     *  where a field that it leaves out has the value of the effect. The line
     *  begins with the row of the start (SPEC.md 1.12, per timer, step 7). */
    @Test
    void aChangeIsCheckedAgainstTheEffectThatRuns() {
        String at = "Timer A: start of row 0: ";
        String tone = at + "a source on pitchToneA whose row ";
        reports("a note, a detune and both", plays(start(STAIRS, 100, DOWN), note(4),
                note(16_383), both(200, LOW), detune(WIDE), note(16_350), note(0),
                detune(DOWN)),
                "row 1: " + at + "level 5 of the source is entry -1" + SCALE,
                "row 3: " + at + "level 5 of the source is entry -50" + SCALE,
                "row 3: " + at + "level 4 of the source is entry -50" + SCALE,
                "row 3: " + at + "level 3 of the source is entry -50" + SCALE,
                "row 3: " + at + "level 2 of the source is entry -50" + SCALE,
                "row 3: " + at + "level 1 of the source is entry -50" + SCALE,
                "row 3: " + at + "level 0 of the source is entry -50" + SCALE,
                "row 4: " + tone + "0 is 5, and the detune has levels 0 to 2",
                "row 4: " + tone + "1 is 4, and the detune has levels 0 to 2",
                "row 4: " + tone + "2 is 3, and the detune has levels 0 to 2",
                "row 5: " + at + "level 2 of the source is entry 16390" + SCALE,
                "row 7: " + at + "level 5 of the source is entry -5" + SCALE,
                "row 7: " + at + "level 4 of the source is entry -4" + SCALE,
                "row 7: " + at + "level 3 of the source is entry -3" + SCALE,
                "row 7: " + at + "level 2 of the source is entry -2" + SCALE,
                "row 7: " + at + "level 1 of the source is entry -1" + SCALE);
        Change all = new Change(Optional.empty(), OptionalInt.empty(),
                Map.of(Register.R0, 1), Optional.of(new Cut(0, 6)), OptionalInt.of(4),
                OptionalInt.empty(), false, false);
        reports("after the mapping, and before the cut", plays(start(STAIRS, 100, DOWN), all),
                "row 1: Timer A: a mapping through transformation 1, and the tune has 0",
                "row 1: " + at + "level 5 of the source is entry -1" + SCALE,
                "row 1: " + at + "the source has 6 rows and the cut ends at row 6");
    }

    /** A stop, a restore and a start that is not deferred end the effect. A
     *  change after them is not checked against it, and one on an idle timer
     *  or under another target has the checks of its values alone. */
    @Test
    void anEffectThatHasEndedIsNotChecked() {
        Change wrong = both(0, LOW);
        reports("a stop", plays(start(STAIRS, 100, DOWN), Tunes.STOP, wrong));
        reports("another target", plays(start(STAIRS, 100, DOWN),
                start(TRIANGLE, Tunes.setting(Register.R8), note(1)), wrong));
        reports("a timer without a start", plays(wrong));
        Row restores = new Row(Map.of(), Map.of(), Set.of(), Map.of(), Set.of(),
                Set.of(Timer.A));
        Start start = start(STAIRS, 100, DOWN);
        Row claims = new Row(Map.of(), Map.of(Timer.A, start), Set.of(), Map.of(),
                Set.of(Timer.A), Set.of());
        Row changes = new Row(Map.of(), Map.of(Timer.A, wrong), Set.of(), Map.of(),
                Set.of(Timer.A), Set.of(Timer.A));
        reports("a restore", tune(Tunes.repeating(List.of(claims, restores, changes), 0)));
    }

    /** A detune is only as long as the levels of the source that runs. A check
     *  of each change against every start on the timer, as for a mapping,
     *  would report this tune: the stairs have six levels, and the last two
     *  detunes three. */
    @Test
    void aShortDetuneIsRightForASourceWithFewLevels() {
        reports("a source with more levels before and after it", plays(
                start(STAIRS, 3_000, DOWN), note(3_010), start(TRIANGLE, 3_020, WIDE),
                detune(FLAT), both(16_383, FLAT), start(STAIRS, 4_000, DOWN), note(5)));
    }

    /**
     * After a deferred start a change is checked against the effect before it
     * too, since the row of the switch is not known (SPEC.md 3.5). A change
     * before the switch leaves the start as it is, so the start can also have
     * the values of its row, up to the next deferred start.
     */
    @Test
    void aChangeIsCheckedAgainstTheDeferredStartsToo() {
        String tone = "a source on pitchToneA whose row ";
        reports("the last start, and the deferred one after it", plays(
                start(TRIANGLE, 100, WIDE), deferred(STAIRS, 200, DOWN), note(16_383),
                detune(FLAT)),
                "row 2: Timer A: start of row 0: level 1 of the source is entry 16403" + SCALE,
                "row 2: Timer A: start of row 0: level 2 of the source is entry 16423" + SCALE,
                "row 3: Timer A: start of row 1: " + tone + "0 is 5, and the detune has levels 0"
                        + " to 2",
                "row 3: Timer A: start of row 1: " + tone + "1 is 4, and the detune has levels 0"
                        + " to 2",
                "row 3: Timer A: start of row 1: " + tone + "2 is 3, and the detune has levels 0"
                        + " to 2");
        reports("the note of its row, with a later detune", plays(start(TRIANGLE, 100, WIDE),
                deferred(TRIANGLE, 200, WIDE), note(300), detune(LOW)),
                "row 3: Timer A: start of row 1: level 0 of the source is entry -50" + SCALE,
                "row 3: Timer A: start of row 1: level 1 of the source is entry -50" + SCALE,
                "row 3: Timer A: start of row 1: level 2 of the source is entry -50" + SCALE);
        reports("up to the next deferred start", plays(start(TRIANGLE, 100, WIDE),
                deferred(TRIANGLE, 200, WIDE), note(300), deferred(STAIRS, 400, DOWN),
                detune(DOWN), both(500, DOWN), detune(LOW), both(400, LOW)));
        reports("a deferred start on an idle timer begins at its row", plays(
                deferred(TRIANGLE, 200, WIDE), note(300), detune(LOW), Tunes.STOP,
                deferred(TRIANGLE, 200, WIDE), note(300), detune(LOW), Tunes.STOP));
        reports("a deferred start on another target", plays(start(TRIANGLE, 100, WIDE),
                deferring(start(TRIANGLE, Tunes.setting(Register.R8), note(200))), note(90),
                detune(DOWN), note(0)),
                "row 4: Timer A: start of row 0: level 1 of the source is entry -1" + SCALE,
                "row 4: Timer A: start of row 0: level 2 of the source is entry -2" + SCALE);
    }

    private static Start deferring(Start start) {
        return new Start(start.source(), start.target(), true, start.change());
    }

    // --------------------------------------------------------------- the loop

    /** An effect goes on across the wrap, and a timer keeps its note and
     *  detune. The rows of the loop are checked with both (SPEC.md 1.12, per
     *  tune, step 4). */
    @Test
    void theRowsOfTheLoopAreCheckedWithTheEffectsOfTheLastRow() {
        String wrap = ", after the wrap: Timer A: ";
        List<Row> goesOn = List.of(on(start(TRIANGLE, 100, WIDE)), on(detune(FLAT)),
                on(note(16_383)), on(start(STAIRS, 200, DOWN)));
        String tone = "row 1" + wrap + "start of row 3: a source on pitchToneA whose row ";
        reports("an effect that goes on", tune(Tunes.repeating(goesOn, 1)),
                tone + "0 is 5, and the detune has levels 0 to 2",
                tone + "1 is 4, and the detune has levels 0 to 2",
                tone + "2 is 3, and the detune has levels 0 to 2");
        reports("no loop", tune(Tunes.once(goesOn)));
        reports("the repeat row starts another one", tune(Tunes.repeating(goesOn, 0)));
        List<Row> stopped = new ArrayList<>(goesOn);
        stopped.add(on(Tunes.STOP));
        reports("the last row stops it", tune(Tunes.repeating(stopped, 1)));
        reports("a start with the note of the last row", tune(Tunes.repeating(List.of(
                on(note(100)), on(start(TRIANGLE, TONE, detune(WIDE))),
                on(both(16_383, FLAT))), 1)),
                "row 1" + wrap + "level 1 of the source is entry 16403" + SCALE,
                "row 1" + wrap + "level 2 of the source is entry 16423" + SCALE);
        reports("a start with the detune of the last row", tune(Tunes.repeating(List.of(
                on(detune(DOWN)), on(start(STAIRS, TONE, note(100))), on(Tunes.STOP),
                on(detune(FLAT))), 1)),
                "row 1" + wrap + "a source on pitchToneA whose row 0 is 5, and the detune has"
                        + " levels 0 to 2",
                "row 1" + wrap + "a source on pitchToneA whose row 1 is 4, and the detune has"
                        + " levels 0 to 2",
                "row 1" + wrap + "a source on pitchToneA whose row 2 is 3, and the detune has"
                        + " levels 0 to 2");
        reports("a deferred start that waits across the wrap", tune(Tunes.repeating(List.of(
                on(start(TRIANGLE, 400, WIDE)), on(detune(LOW)), on(note(300)),
                on(deferred(TRIANGLE, 200, WIDE))), 1)),
                "row 1" + wrap + "start of row 3: level 0 of the source is entry -50" + SCALE,
                "row 1" + wrap + "start of row 3: level 1 of the source is entry -50" + SCALE,
                "row 1" + wrap + "start of row 3: level 2 of the source is entry -50" + SCALE);
        reports("the detune of a deferred start, found in the third pass", tune(
                Tunes.repeating(List.of(on(start(TRIANGLE, 100, FLAT)), on(note(16_363)),
                        on(note(100)), on(deferring(start(TRIANGLE, TONE,
                                change(OptionalInt.empty(), OptionalInt.empty())))),
                        on(deferring(start(SHAPES, BUZZER, detune(WIDE))))), 1)),
                "row 1" + wrap + "start of row 3: level 2 of the source is entry 16403" + SCALE);
        reports("a deferred start that waits in the loop alone", plays(
                deferred(TRIANGLE, 200, WIDE), note(300), detune(LOW)),
                "row 2" + wrap + "start of row 0: level 0 of the source is entry -50" + SCALE,
                "row 2" + wrap + "start of row 0: level 1 of the source is entry -50" + SCALE,
                "row 2" + wrap + "start of row 0: level 2 of the source is entry -50" + SCALE);
    }

    // --------------------------------------------------------------- the cost

    /** A change of the note in each row reads the rows of its source once. */
    @Test
    void aNoteInEachRowReadsItsSourceOnce() {
        List<Integer> levels = new ArrayList<>();
        for (int at = 0; at < 4_096; at++) {
            levels.add(at % 6);
        }
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < 16_384; at++) {
            int note = 5 + at * 7 % 16_379;
            rows.add(on(at % 4_096 == 0 ? start(at / 4_096 % 2 + 1, note, DOWN)
                    : at % 3 == 0 ? both(note, DOWN) : note(note)));
        }
        Tune tune = tune(List.of(Tunes.repeating("one", levels, 0),
                Tunes.repeating("two", levels, 0)), Tunes.repeating(rows, 1));
        Check.Work work = new Check.Work();
        assertEquals(List.of(), Check.of(tune, work));
        assertEquals(List.of(0, 0, 2 * 4_096), List.of(work.rows, work.starts, work.sources),
                "the rows, the starts and the source rows read");
    }

    // ----------------------------------------------------------- the warnings

    private static Row sets(Row row, int... pairs) {
        return new Row(SilentTest.sets(pairs).registers(), row.operations(), row.syncs(),
                row.syncSteps(), row.claims(), row.restores());
    }

    /** The warnings of a tune without errors, which must be {@code lines}. */
    private static void warns(String named, Tune tune, String... lines) {
        reports(named, tune);
        assertEquals(List.of(lines), Check.writing(tune), named);
    }

    /** An effect on a pitch target runs on each register of its target, also
     *  where a row of its source has fewer values (SPEC.md 6.2(b)). */
    @Test
    void theRulesOfAWriterReadTheRegistersOfAPitchTarget() {
        Row tone = on(start(TRIANGLE, 100, WIDE));
        Row buzzer = on(start(SHAPES, BUZZER, both(100, WIDE)));
        Row empty = Tunes.EMPTY;
        warns("rule 1 on the high bits of a tone",
                tune(Tunes.repeating(List.of(tone, sets(empty, 1, 2)), 0)),
                "row 1: Timer A runs on R0, and this row sets it");
        warns("rule 1 on the high byte of the envelope", tune(Tunes.repeating(List.of(buzzer,
                sets(empty, 12, 2), sets(empty, 11, 2, 13, 8)), 0)),
                "rows 1 to 2: Timer A runs on R11 from row 0, and 2 of them set it");
        warns("rule 1(c), the shape", tune(Tunes.repeating(List.of(buzzer,
                sets(empty, 13, 8)), 0)));
        warns("rule 1(d), with a note on the repeat row",
                tune(Tunes.repeating(List.of(tone, on(note(120)), empty), 1)),
                "the tune repeats to row 1, and Timer A runs on R0 when its last row has played:"
                        + " the wrap resumes with the timer running from the pass before");
        warns("rule 1(d), with a reset on the repeat row", tune(Tunes.repeating(List.of(tone,
                on(new Change(Optional.empty(), OptionalInt.empty(), Map.of(), Optional.empty(),
                        OptionalInt.of(120), OptionalInt.empty(), true, true))), 1)));
        warns("rule 1(f)", tune(Tunes.repeating(List.of(tone, new Row(Map.of(), Map.of(),
                Set.of(Voice.A, Voice.B), Map.of(), Set.of(), Set.of())), 0)),
                "row 1: Timer A runs on R0, and this row syncs voice A: the frame leaves the"
                        + " sync to the effect");
        warns("rule 2", tune(Tunes.repeating(List.of(new Row(Map.of(), Map.of(
                Timer.A, start(TRIANGLE, 100, WIDE), Timer.B, start(TRIANGLE,
                        Tunes.setting(Register.R1), note(1)),
                Timer.C, start(TRIANGLE, new PitchTone(Voice.B), both(1, FLAT)),
                Timer.D, start(TRIANGLE, Tunes.setting(Register.R13), note(1))), Set.of(),
                Map.of(), Set.of(), Set.of()),
                on(Timer.C, start(SHAPES, BUZZER, both(100, WIDE)))), 0)),
                "row 0: Timer B starts on R1, where Timer A runs: rule 2 leaves the order of two"
                        + " timers writing one register to the writer",
                "row 1: Timer C starts on R13, where Timer D runs: rule 2 leaves the order of"
                        + " two timers writing one register to the writer");
        warns("rule 5(d)", tune(Tunes.repeating(List.of(sets(empty, 7, 57), tone, empty,
                on(Tunes.STOP)), 0)),
                "rows 1 to 2: Timer A runs on R0 in 2 of them while voice A has volume 0 or its"
                        + " tone off");
    }

    /** The filter of rule 5 leaves the last period before a pitch target in
     *  its row, as for every other effect on the period, and keeps the scales
     *  and the detunes. */
    @Test
    void theFilterKeepsThePeriodBeforeAPitchTarget() {
        Row empty = Tunes.EMPTY;
        Tune tune = tune(Tunes.repeating(List.of(sets(empty, 0, 1, 7, 57), sets(empty, 0, 2),
                sets(empty, 0, 3), on(Timer.B, start(TRIANGLE, 100, WIDE)), on(Timer.B, note(9)),
                sets(on(Timer.B, Tunes.STOP), 0, 6), sets(empty, 7, 56)), 0));
        reports("no errors", tune);
        Unheard.Filtered heard = Unheard.of(tune);
        assertEquals(2, heard.left());
        assertEquals(tune(Tunes.repeating(List.of(sets(empty, 0, 1, 7, 57), empty,
                sets(empty, 0, 3), on(Timer.B, start(TRIANGLE, 100, WIDE)), on(Timer.B, note(9)),
                on(Timer.B, Tunes.STOP), sets(empty, 0, 6, 7, 56)), 0)), heard.tune());
    }
}
