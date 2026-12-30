package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Metadata;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * Compares the record of {@code doc/tunes/example.json}, as {@link Record}
 * makes it, with the example in SPEC.md 7.6: the header and one pass.
 */
final class RecordTest {

    private static final Path SPEC = Path.of("doc/SPEC.md");
    private static final Path EXAMPLE = Path.of("doc/tunes/example.json");

    /** The indented lines of 7.6: the header and one pass. */
    private static List<String> quoted() throws IOException {
        List<String> lines = Files.readAllLines(SPEC);
        int from = -1;
        for (int at = 0; at < lines.size(); at++) {
            if (lines.get(at).startsWith("**7.6 ")) {
                from = at;
            }
        }
        assertTrue(from >= 0, SPEC + " has no clause 7.6");
        List<String> out = new ArrayList<>();
        for (int at = from; at < lines.size(); at++) {
            String said = lines.get(at);
            if (said.startsWith("    {")) {
                out.add(said.strip());
            } else if (!out.isEmpty()) {
                break;
            }
        }
        return out;
    }

    @Test
    void theExampleOfSevenSixIsTheRecordOfTheExampleTune() throws IOException {
        Tune tune = Tunes.tune(Text.read(Files.readString(EXAMPLE)), 1);
        List<String> quoted = quoted();
        assertEquals(1 + Tunes.size(tune.table()), quoted.size(),
                SPEC + " 7.6 lists the first line and one pass");
        assertEquals(Record.record(tune), quoted, SPEC + " 7.6 is not the record of " + EXAMPLE);
    }

    /** The record of a start of setVoiceA with a transformation for only the
     *  volume. The header has V5 as its entries, and the mapping of the start
     *  is an array with a number for each part (SPEC.md 7.3, 7.4). */
    @Test
    void aStartRecordsItsMapping() {
        List<String> entries = new ArrayList<>();
        for (int entry : Fade.volumes(5).entries()) {
            entries.add(String.valueOf(entry));
        }
        assertEquals(List.of(
                "{\"rate\":50,\"timers\":[\"A\"],\"sources\":[{\"rows\":[28,1,15,214,0,12],"
                        + "\"repeat\":0}],\"transformations\":[[" + String.join(",", entries)
                        + "]]}",
                "{\"result\":0,\"w\":{\"7\":62},\"e\":{\"A\":{\"start\":{\"target\":"
                        + "\"setVoiceA\",\"source\":1,\"prescaler\":200,\"count\":192,"
                        + "\"timerReset\":true,\"placeReset\":true,\"deferred\":false,"
                        + "\"mapping\":[0,0,1],\"first\":0,\"last\":1}}}}",
                "{\"result\":0,\"w\":{},\"e\":{}}"), Record.record(Fade.wide()));
    }

    /** The record of the fade. The start has the identity for every register,
     *  and a mapping of 0. Each change has the part that it sets, by the
     *  number of the register, and the two resets. V15 to V0 are 1 to 16, in
     *  the order in which the rows use them (SPEC.md 1.9, 7.4). */
    @Test
    void aFadeRecordsAChangeOfTheMappingAFrame() {
        Tune fade = Fade.tune();
        List<String> record = Record.record(fade, Fade.ROWS + 5);
        assertEquals(1 + Fade.ROWS + 1, record.size(), "the record ends at the -1 line");
        assertTrue(record.get(0).startsWith("{\"rate\":50,\"timers\":[\"A\"],\"sources\":"
                + "[{\"rows\":[28,1,15],\"repeat\":0}],\"transformations\":[[0,1,2,3,"),
                record.get(0));
        assertTrue(record.get(0).contains(",13,14,15],[0,0,1,2,3,"),
                "V14 follows V15, 16 entries each: " + record.get(0));
        assertEquals(16, record.get(0).split("\\],\\[").length, "sixteen transformations");
        assertTrue(record.get(0).endsWith(",0,0,0]]}"), "V0 is last: " + record.get(0));
        assertTrue(record.get(1).endsWith(",\"deferred\":false,\"mapping\":0,\"first\":0,"
                + "\"last\":0}}}}"),
                record.get(1));
        for (int n = 1; n <= 16; n++) {
            assertEquals("{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"timerReset\":false,"
                    + "\"placeReset\":false,\"mapping\":{\"8\":" + n + "}}}}}", record.get(1 + n));
        }
        assertEquals("{\"result\":0,\"w\":{\"8\":0},\"e\":{\"A\":{\"stop\":{}}}}",
                record.get(Fade.ROWS));
        assertEquals("{\"result\":-1}", record.get(Fade.ROWS + 1));
    }

    /** A change on a timer without starts is in the record as the row has it
     *  (SPEC.md 7.4). The timer is still not one of the timers of the tune
     *  (1.10). */
    @Test
    void aChangeOnATimerOfNoStartIsRecorded() {
        Tune tune = Lists.tune("", "", "", 50, Tunes.once(List.of(
                new YMXS.Row(java.util.Map.of(), java.util.Map.of(YMXS.Timer.C,
                        Tunes.remap(Lists.through(YMXS.Register.R8, Fade.volumes(5)))),
                        java.util.Set.of(), java.util.Map.of(), Set.of(), Set.of()))));
        List<String> record = Record.record(tune);
        assertTrue(record.get(0).startsWith("{\"rate\":50,\"timers\":[],\"sources\":[],"
                + "\"transformations\":[[0,0,0,1,"), record.get(0));
        assertEquals("{\"result\":0,\"w\":{},\"e\":{\"C\":{\"change\":{\"timerReset\":false,"
                + "\"placeReset\":false,\"mapping\":{\"8\":1}}}}}", record.get(1));
    }

    /** A start has its cut in the record, and a change of the cut the new one
     *  (SPEC.md 7.4). */
    @Test
    void aStartAndAChangeRecordTheirCuts() {
        assertEquals(List.of(
                "{\"rate\":50,\"timers\":[\"A\"],\"sources\":[{\"rows\":[0,5,10,15,10,5],"
                        + "\"repeat\":0}],\"transformations\":[]}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"start\":{\"target\":\"setR8\","
                        + "\"source\":1,\"prescaler\":4,\"count\":100,\"timerReset\":true,"
                        + "\"placeReset\":true,\"deferred\":false,\"mapping\":0,\"first\":1,"
                        + "\"last\":3}}}}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"timerReset\":false,"
                        + "\"placeReset\":false,\"first\":2,\"last\":5}}}}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"stop\":{}}}}"),
                Record.record(TextTest.cuts()));
    }

    /**
     * A start has every value in the record, also those that its timer keeps, and a cut of the whole source where it does not have one. A
     * change has only the fields that it sets, and the two resets. A timer
     * keeps its values when the tune repeats. The start in row 1 therefore
     * has the count of row 0, 100, in the first pass, and that of row 2, 90,
     * in the second (SPEC.md 1.7, 7.4).
     */
    @Test
    void aStartRecordsTheValuesItsTimerKeepsThroughTheWrap() {
        YMXS.Source square = Tunes.repeating("square", List.of(15, 0), 0);
        YMXS.Change rate = new YMXS.Change(java.util.Optional.of(YMXS.Prescaler.BY_4),
                java.util.OptionalInt.of(100), Lists.through(YMXS.Register.R8,
                        Fade.volumes(5)), java.util.Optional.empty(), false, false);
        YMXS.Start bare = new YMXS.Start(Lists.source(square), java.util.Optional.of(
                Tunes.setting(YMXS.Register.R8)), false, new YMXS.Change(
                java.util.Optional.empty(), java.util.OptionalInt.empty(), java.util.Map.of(),
                java.util.Optional.empty(), true, true));
        Tune tune = Lists.tune("", "", "", 50, Tunes.repeating(List.of(
                new YMXS.Row(java.util.Map.of(), java.util.Map.of(YMXS.Timer.A, rate),
                        Set.of(), java.util.Map.of(), Set.of(), Set.of()),
                new YMXS.Row(java.util.Map.of(), java.util.Map.of(YMXS.Timer.A, bare),
                        Set.of(), java.util.Map.of(), Set.of(), Set.of()),
                new YMXS.Row(java.util.Map.of(), java.util.Map.of(YMXS.Timer.A,
                        Tunes.bend(YMXS.Prescaler.BY_4, 90)), Set.of(), java.util.Map.of(), Set.of(), Set.of())),
                1));
        assertEquals(List.of(), Check.of(tune));
        String start = "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"start\":{\"target\":\"setR8\","
                + "\"source\":1,\"prescaler\":4,\"count\":N,\"timerReset\":true,"
                + "\"placeReset\":true,\"deferred\":false,\"mapping\":[1],\"first\":0,"
                + "\"last\":1}}}}";
        List<String> record = Record.record(tune, 6);
        assertEquals("{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"prescaler\":4,"
                + "\"count\":100,\"timerReset\":false,\"placeReset\":false,\"mapping\":{\"8\":1}}}}}",
                record.get(1));
        assertEquals(start.replace("N", "100"), record.get(2), "the first pass");
        assertEquals("{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"prescaler\":4,"
                + "\"count\":90,\"timerReset\":false,\"placeReset\":false}}}}", record.get(3));
        assertEquals(start.replace("N", "90"), record.get(4), "the second pass, after the wrap");
    }

    /** {@code s} has the voices that the row syncs. It comes after {@code w},
     *  and only where there are any (SPEC.md 7.4). */
    @Test
    void aFrameListsTheVoicesItsRowSyncs() {
        Tune tune = TextTest.syncs();
        List<String> lines = Record.record(tune);
        assertEquals("{\"result\":0,\"w\":{\"0\":100,\"1\":1,\"7\":56},\"s\":[\"A\"],\"e\":{}}",
                lines.get(1));
        assertEquals("{\"result\":0,\"w\":{\"2\":50},\"s\":[\"B\",\"C\"],\"e\":{}}",
                lines.get(3));
        assertTrue(!lines.get(2).contains("\"s\""), lines.get(2));
    }

    /** {@code lengths} has each voice with a sync length other than 1 after
     *  the row. It comes after {@code w} and {@code s}. A voice keeps its
     *  length, so it is also there for a row that does not set it, and when
     *  the tune repeats (SPEC.md 1.6, 7.4). */
    @Test
    void aFrameListsTheSyncLengthsOfItsRow() {
        List<String> lines = Record.record(TextTest.syncSteps(), 5);
        assertTrue(lines.get(2).startsWith("{\"result\":0,\"w\":{},\"lengths\":{\"A\":2},"
                + "\"e\":{\"A\":{\"start\":"), lines.get(2));
        assertEquals("{\"result\":0,\"w\":{\"2\":50},\"s\":[\"B\",\"C\"],"
                + "\"lengths\":{\"A\":2,\"B\":3,\"C\":8},\"e\":{}}", lines.get(3),
                "voice A keeps the length of row 1");
        assertTrue(!lines.get(1).contains("\"lengths\""), lines.get(1));
        assertEquals("{\"result\":0,\"w\":{\"0\":100,\"1\":1,\"7\":56},\"s\":[\"A\"],"
                + "\"lengths\":{\"A\":2,\"B\":3,\"C\":8},\"e\":{}}", lines.get(4),
                "row 0 after the wrap");
    }

    /** In the record of a tune of version 12 every row has the lengths of its
     *  file, in every pass (json.md 5.5). Voice A has 2, 2, 2 and 3. Voice C
     *  has 5 in row 3 only, since the repeat row, row 1, sets it to 1 again.
     */
    @Test
    void aTuneOfVersionTwelveRecordsTheSyncLengthOfItsRows() {
        List<String> lines = Record.record(TextTest.twelveSteps(), 8);
        List<String> lengths = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            int at = line.indexOf("\"lengths\":");
            lengths.add(at < 0 ? "" : line.substring(at, line.indexOf('}', at) + 1));
        }
        String a = "\"lengths\":{\"A\":2}";
        String three = "\"lengths\":{\"A\":3,\"C\":5}";
        assertEquals(List.of(a, a, a, three, a, a, three), lengths);
    }

    /** A start on {@code syncVoiceA} has that name in the record. The writes
     *  of the sync at the start are not in it (SPEC.md 7.1, 7.4). */
    @Test
    void aStartOnASyncVoiceTargetRecordsItsName() {
        List<String> lines = Record.record(TextTest.syncVoice());
        assertEquals("{\"result\":0,\"w\":{\"7\":62},\"lengths\":{\"A\":4},\"e\":{\"A\":"
                + "{\"start\":{\"target\":\"syncVoiceA\",\"source\":1,\"prescaler\":4,"
                + "\"count\":100,\"timerReset\":true,\"placeReset\":true,\"deferred\":false,"
                + "\"mapping\":0,\"first\":0,\"last\":1}}}}", lines.get(1));
        assertTrue(lines.get(2).contains("\"lengths\":{\"A\":4}"), lines.get(2));
        assertTrue(!lines.get(3).contains("\"lengths\""), lines.get(3));
    }

    /** {@code claims} and {@code restores} have the timers that the row
     *  claims and restores. They come after {@code w} and before {@code e}.
     *  The timers in the header include every explicit timer (SPEC.md 1.10,
     *  7.3, 7.4). */
    @Test
    void aFrameListsTheTimersItsRowClaimsAndRestores() {
        List<String> lines = Record.record(TextTest.claims());
        assertTrue(lines.get(0).startsWith("{\"rate\":50,\"timers\":[\"A\",\"D\"],"),
                lines.get(0));
        assertTrue(lines.get(1).startsWith("{\"result\":0,\"w\":{\"7\":56},\"claims\":[\"A\"],"
                + "\"e\":{\"A\":{\"start\":"), lines.get(1));
        assertEquals("{\"result\":0,\"w\":{},\"claims\":[\"D\"],\"restores\":[\"D\"],"
                + "\"e\":{\"A\":{\"change\":{\"count\":61,\"timerReset\":false,"
                + "\"placeReset\":false}}}}", lines.get(2));
        assertEquals("{\"result\":0,\"w\":{},\"restores\":[\"A\"],\"e\":{\"A\":"
                + "{\"stop\":{}}}}", lines.get(3));
    }

    /**
     * The header has the scales and the detunes after the transformations. A
     * start on a pitch target has the note and the detune that its timer keeps
     * after the row, and a mapping of 0 also where the timer keeps a part for
     * a register of the target. A change has the note and the detune that it
     * sets, after its mapping and before its cut. The start in row 1 has the
     * note of row 3 after the wrap (SPEC.md 7.3, 7.4).
     */
    @Test
    void aStartOnAPitchTargetRecordsItsNoteAndItsDetune() {
        Change note = pitch(OptionalInt.of(900), OptionalInt.empty());
        Tune tune = new Tune(new Metadata("", "", ""), 50,
                List.of(Tunes.repeating("levels", List.of(0, 1), 0),
                new YMXS.Source("shapes", Tunes.repeating(List.of(List.of(1, 8)), 0))),
                List.of(new YMXS.Transformation("none", List.of(0))),
                Tunes.repeating(List.of(
                        on(new Change(Optional.of(YMXS.Prescaler.BY_4), OptionalInt.of(100),
                                Map.of(Register.R0, 1), Optional.of(new YMXS.Cut(0, 0)),
                                OptionalInt.of(700), OptionalInt.of(2), false, false)),
                        on(start(1, new YMXS.PitchTone(Voice.A), pitch(OptionalInt.empty(),
                                OptionalInt.empty()))),
                        on(start(2, new YMXS.PitchBuzzer(), pitch(OptionalInt.of(0),
                                OptionalInt.of(1)))),
                        on(note), on(pitch(OptionalInt.empty(), OptionalInt.of(2))),
                        on(start(1, Tunes.setting(Register.R1), pitch(OptionalInt.empty(),
                                OptionalInt.empty())))), 1),
                Optional.of(new YMXS.Scale(250_478_592, 512)),
                Optional.of(new YMXS.Scale(15_654_912, 1_024)),
                List.of(new YMXS.Detune("flat", List.of(0, 0)),
                        new YMXS.Detune("down", List.of(12, -3))));
        assertEquals(List.of(), Check.of(tune));
        String begins = "\",\"source\":1,\"prescaler\":4,\"count\":100,\"timerReset\":true,"
                + "\"placeReset\":true,\"deferred\":false,\"mapping\":0,";
        assertEquals(List.of(
                "{\"rate\":50,\"timers\":[\"A\"],\"sources\":[{\"rows\":[0,1],\"repeat\":0},"
                        + "{\"rows\":[1,8],\"repeat\":0}],\"transformations\":[[0]],"
                        + "\"toneScale\":{\"period\":250478592,\"octave\":512},"
                        + "\"buzzerScale\":{\"period\":15654912,\"octave\":1024},"
                        + "\"detunes\":[[0,0],[12,-3]]}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"prescaler\":4,"
                        + "\"count\":100,\"timerReset\":false,\"placeReset\":false,"
                        + "\"mapping\":{\"0\":1},\"note\":700,\"detune\":2,\"first\":0,"
                        + "\"last\":0}}}}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"start\":{\"target\":\"pitchToneA"
                        + begins + "\"note\":700,\"detune\":2,\"first\":0,\"last\":1}}}}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"start\":{\"target\":\"pitchBuzzer"
                        + begins.replace("\"source\":1", "\"source\":2")
                        + "\"note\":0,\"detune\":1,\"first\":0,\"last\":0}}}}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"timerReset\":false,"
                        + "\"placeReset\":false,\"note\":900}}}}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"timerReset\":false,"
                        + "\"placeReset\":false,\"detune\":2}}}}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"start\":{\"target\":\"setR1"
                        + begins + "\"first\":0,\"last\":1}}}}",
                "{\"result\":0,\"w\":{},\"e\":{\"A\":{\"start\":{\"target\":\"pitchToneA"
                        + begins + "\"note\":900,\"detune\":2,\"first\":0,\"last\":1}}}}"),
                Record.record(tune, 8));
        Tune tone = new Tune(new Metadata("", "", ""), 50, tune.sources(), List.of(),
                Tunes.once(List.of(Tunes.EMPTY)), tune.toneScale(), Optional.empty(),
                List.of());
        assertEquals("{\"rate\":50,\"timers\":[],\"sources\":[{\"rows\":[0,1],\"repeat\":0},"
                + "{\"rows\":[1,8],\"repeat\":0}],\"transformations\":[],\"toneScale\":"
                + "{\"period\":250478592,\"octave\":512}}", Record.record(tone).get(0),
                "a tune with one scale alone");
    }

    /**
     * The mapping of a change has the level part and the shape part that it
     * sets, after the parts of registers. That of a start is a list of the
     * parts that its target uses: the level part on a tone, and then the shape
     * part on the buzzer. It is 0 where each of them is 0. The start in row 1
     * has the level part of row 3 after the wrap (SPEC.md 7.4).
     */
    @Test
    void aStartOnAPitchTargetRecordsItsLevelPartAndItsShapePart() {
        Tune tune = new Tune(new Metadata("", "", ""), 50,
                List.of(Tunes.repeating("levels", List.of(0, 1), 0),
                new YMXS.Source("shapes", Tunes.repeating(List.of(List.of(1, 1)), 0))),
                List.of(new YMXS.Transformation("swapped", List.of(1, 0)),
                        new YMXS.Transformation("shapes", List.of(8, 10))),
                Tunes.repeating(List.of(
                        on(new Change(Optional.of(YMXS.Prescaler.BY_4), OptionalInt.of(100),
                                Map.of(Register.R9, 1), Optional.empty(), OptionalInt.of(700),
                                OptionalInt.of(1), OptionalInt.of(1), OptionalInt.of(2), false,
                                false)),
                        on(start(1, new YMXS.PitchTone(Voice.A), Tunes.remap(Map.of()))),
                        on(start(2, new YMXS.PitchBuzzer(), Tunes.remap(Map.of()))),
                        on(through(OptionalInt.of(0), OptionalInt.empty())),
                        on(start(2, new YMXS.PitchBuzzer(), Tunes.remap(Map.of()))),
                        on(through(OptionalInt.empty(), OptionalInt.of(0))),
                        on(start(2, new YMXS.PitchBuzzer(), Tunes.remap(Map.of()))),
                        on(start(1, Tunes.setting(Register.R9), through(OptionalInt.of(1),
                                OptionalInt.of(2)))),
                        on(through(OptionalInt.of(0), OptionalInt.empty()))), 1),
                Optional.of(new YMXS.Scale(250_478_592, 512)),
                Optional.of(new YMXS.Scale(15_654_912, 1_024)),
                List.of(new YMXS.Detune("flat", List.of(0, 0))));
        assertEquals(List.of(), Check.of(tune));
        String frame = "{\"result\":0,\"w\":{},\"e\":{\"A\":{";
        String change = frame + "\"change\":{\"timerReset\":false,\"placeReset\":false,"
                + "\"mapping\":";
        String begins = ",\"prescaler\":4,\"count\":100,\"timerReset\":true,"
                + "\"placeReset\":true,\"deferred\":false,\"mapping\":";
        String tone = frame + "\"start\":{\"target\":\"pitchToneA\",\"source\":1" + begins;
        String buzzer = frame + "\"start\":{\"target\":\"pitchBuzzer\",\"source\":2" + begins;
        String pitch = ",\"note\":700,\"detune\":1,\"first\":0,\"last\":";
        assertEquals(List.of(
                frame + "\"change\":{\"prescaler\":4,\"count\":100,\"timerReset\":false,"
                        + "\"placeReset\":false,\"mapping\":{\"9\":1,\"level\":1,\"shape\":2},"
                        + "\"note\":700,\"detune\":1}}}}",
                tone + "[1]" + pitch + "1}}}}",
                buzzer + "[1,2]" + pitch + "0}}}}",
                change + "{\"level\":0}}}}}",
                buzzer + "[0,2]" + pitch + "0}}}}",
                change + "{\"shape\":0}}}}}",
                buzzer + "0" + pitch + "0}}}}",
                frame + "\"start\":{\"target\":\"setR9\",\"source\":1" + begins
                        + "[1],\"first\":0,\"last\":1}}}}",
                change + "{\"level\":0}}}}}",
                tone + "0" + pitch + "1}}}}",
                buzzer + "[0,2]" + pitch + "0}}}}"),
                Record.record(tune, 12).subList(1, 12));
    }

    private static Change pitch(OptionalInt note, OptionalInt detune) {
        return new Change(Optional.empty(), OptionalInt.empty(), Map.of(), Optional.empty(),
                note, detune, false, false);
    }

    /** A change of the level part, the shape part or both. */
    private static Change through(OptionalInt level, OptionalInt shape) {
        return new Change(Optional.empty(), OptionalInt.empty(), Map.of(), Optional.empty(),
                OptionalInt.empty(), OptionalInt.empty(), level, shape, false, false);
    }

    /** A start with both resets, and with the note, the detune, the level part
     *  and the shape part of {@code change}. */
    private static YMXS.Start start(int source, YMXS.Target target, Change change) {
        return new YMXS.Start(source, Optional.of(target), false, new Change(Optional.empty(),
                OptionalInt.empty(), Map.of(), Optional.empty(), change.note(), change.detune(),
                change.levelPart(), change.shapePart(), true, true));
    }

    private static YMXS.Row on(YMXS.Operation operation) {
        return new YMXS.Row(Map.of(), Map.of(YMXS.Timer.A, operation), Set.of(), Map.of(),
                Set.of(), Set.of());
    }
}
