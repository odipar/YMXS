package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Tune;

/**
 * The record of SPEC.md 7 against the example of 7.6.
 *
 * <p>SPEC.md 7 defines the record a recorder produces: the figures of the
 * tune once, then one line a frame. This is a recorder of one pass, and it
 * reads the five lines of 7.6 out of the document and requires them equal
 * to the record of {@code doc/tunes/example.json}, so the example stays
 * measured where the clause is reworded.
 */
final class RecordTest {

    private static final Path SPEC = Path.of("doc/SPEC.md");
    private static final Path EXAMPLE = Path.of("doc/tunes/example.json");

    /** The indented lines of 7.6: the first line and one pass. */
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

    /** The record of the start that maps the volume of setVoiceA alone:
     *  the first line lists V5 by its entries, and the start records its
     *  mapping as an array of a number a part (SPEC.md 7.3, 7.4). */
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

    /** The record of the fade: a start whose timer keeps the identity for
     *  every register of its target records 0, and each change the part it
     *  sets, keyed by register number, and its two resets, V15 to V0
     *  numbered 1 to 16 in the order the rows map through them (SPEC.md
     *  1.9, 7.4). */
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

    /** A change on a timer outside the timers of the tune is recorded as
     *  the row has it (SPEC.md 7.4), and leaves the timers as they are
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

    /** A start records its cut, and a change of the cut the cut it sets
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
     * A start records the target, the prescaler, the count and the parts
     * its timer keeps after its row, and the cut of the whole table where it
     * has none; a change records the fields it has and its two resets. The
     * values a timer keeps run on through the wrap, so the start of row 1
     * records the count of 100 of row 0 in the first pass and the count of
     * 90 of row 2 in the second (SPEC.md 1.7, 7.4).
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
                + "\"source\":1,\"prescaler\":4,\"count\":%d,\"timerReset\":true,"
                + "\"placeReset\":true,\"deferred\":false,\"mapping\":[1],\"first\":0,"
                + "\"last\":1}}}}";
        List<String> record = Record.record(tune, 6);
        assertEquals("{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"prescaler\":4,"
                + "\"count\":100,\"timerReset\":false,\"placeReset\":false,\"mapping\":{\"8\":1}}}}}",
                record.get(1));
        assertEquals(start.formatted(100), record.get(2), "the first pass");
        assertEquals("{\"result\":0,\"w\":{},\"e\":{\"A\":{\"change\":{\"prescaler\":4,"
                + "\"count\":90,\"timerReset\":false,\"placeReset\":false}}}}", record.get(3));
        assertEquals(start.formatted(90), record.get(4), "the second pass, after the wrap");
    }

    /** A frame's line lists the voices the row syncs as {@code s}, after
     *  {@code w}, where the row syncs one (SPEC.md 7.4). */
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

    /** A frame's line lists each voice whose sync length after the row is
     *  other than 1 as {@code lengths}, after {@code w} and {@code s}, keyed
     *  by its letter with the length: the line of a row that leaves a
     *  voice's length lists the length the voice keeps, through the wrap
     *  (SPEC.md 1.6, 7.4). */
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

    /** The record of a tune of version 12 has the sync length of each voice
     *  at each row in every pass, as the lengths its rows set (json.md 5.5):
     *  voice A at 2, 2, 2 and 3, and voice C at 5 on row 3 alone, the repeat
     *  row 1 setting it back to 1. */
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

    /** The line of a start on {@code syncVoiceA} has that target name, and
     *  the writes of a sync at a start are outside the record (SPEC.md 7.1,
     *  7.4). */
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

    /** A frame's line lists the timers its row claims as {@code claims} and
     *  those it restores as {@code restores}, after {@code w}, before {@code
     *  e}, and the timers of the first line include each explicit timer
     *  (SPEC.md 1.10, 7.3, 7.4). */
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

}
