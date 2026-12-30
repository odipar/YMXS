package org.ymxs;

import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Metadata;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Detune;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Scale;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * Tests JSON: every tune in {@code doc/tunes} is read and written back, and
 * so is a tune built here with a start, a change and a stop.
 */
final class TextTest {

    /** How many operations the tunes in {@code doc/tunes} have: starts,
     *  changes of the prescaler and the count, of the mapping, of the cut, of
     *  the note and of the detune, and stops. A new tune or a change of the
     *  format changes these figures. */
    private static final int STARTS = 186;
    private static final int RETUNES = 77;
    private static final int STOPS = 170;
    private static final int REMAPS = 15;
    private static final int RECUTS = 10;
    private static final int NOTES = 3;
    private static final int DETUNES = 1;

    private static List<Path> tunes() throws IOException {
        try (Stream<Path> at = Files.list(Path.of("doc/tunes"))) {
            return at.filter(one -> one.toString().endsWith(".json")).sorted().toList();
        }
    }

    /** One byte order mark at the start of a file is skipped (json.md 1.3).
     *  In a name it is a character like any other. */
    @Test
    void aByteOrderMarkAtTheStartIsSkipped() throws IOException {
        String said = Files.readString(Path.of("doc/tunes/example.json"));
        Multi read = Text.read(said);
        assertEquals(read, Text.read("\uFEFF" + said));
        assertEquals(List.of(read), Text.readAll("\uFEFF" + said));
        assertThrows(IllegalArgumentException.class, () -> Text.read("\uFEFF\uFEFF" + said));
        assertEquals("this is not JSON: EOF", assertThrows(IllegalArgumentException.class,
                () -> Text.read("\uFEFF")).getMessage());
        String title = read.tunes().get(0).metadata().title();
        assertEquals("\uFEFF" + title, Text.read(said.replace('"' + title + '"',
                "\"\uFEFF" + title + '"')).tunes().get(0).metadata().title());
    }

    @Test
    void everyTuneReadsBackAsItStands() throws IOException {
        List<Path> tunes = tunes();
        assertTrue(tunes.size() >= 4, () -> "only " + tunes.size()
                + " tunes read; the check is asleep");
        for (Path at : tunes) {
            String text = Files.readString(at);
            Multi multi = Text.read(text);
            assertEquals(text, Text.write(multi), at + " does not write back as it reads");
            assertEquals(multi, Text.read(Text.write(multi)), at + " is not the multi it was");
        }
    }

    @Test
    void theTunesHoldWhatTheirTextStates() throws IOException {
        long rows = 0;
        long starts = 0;
        long retunes = 0;
        long stops = 0;
        long remaps = 0;
        long recuts = 0;
        long notes = 0;
        long detunes = 0;
        for (Path at : tunes()) {
            for (Tune tune : Text.read(Files.readString(at)).tunes()) {
                rows += Tunes.size(tune.table());
                for (Row row : Tunes.rows(tune)) {
                    for (Operation effect : row.operations().values()) {
                        switch (effect) {
                            case Start ignored -> starts++;
                            case Change change -> {
                                retunes += change.count().isPresent() ? 1 : 0;
                                remaps += change.mapping().isEmpty() ? 0 : 1;
                                recuts += change.cut().isPresent() ? 1 : 0;
                                notes += change.note().isPresent() ? 1 : 0;
                                detunes += change.detune().isPresent() ? 1 : 0;
                            }
                            case YMXS.Stop ignored -> stops++;
                        }
                    }
                }
            }
        }
        assertEquals(3400, rows, "the rows of the tunes under doc/tunes");
        assertEquals(STARTS, starts, "their starts");
        assertEquals(RETUNES, retunes, "their changes of the count");
        assertEquals(STOPS, stops, "their stops");
        assertEquals(REMAPS, remaps, "their changes of the mapping");
        assertEquals(RECUTS, recuts, "their changes of the cut");
        assertEquals(NOTES, notes, "their changes of the note");
        assertEquals(DETUNES, detunes, "their changes of the detune");
    }

    /** A tune with a start, a change and a stop, written and read back. */
    @Test
    void everyShapeSurvivesTheRoundTrip() {
        Source square = Tunes.repeating("square 15", List.of(15, 0), 0);
        Source drum = Tunes.once("drum", List.of(8, 12, 15, 13, 5));
        Source buzzer = Tunes.repeating("buzzer", List.of(10), 0);
        List<Row> rows = new ArrayList<>();
        rows.add(Tunes.EMPTY);
        // the largest value for every register
        Map<Register, Integer> all = new java.util.EnumMap<>(Register.class);
        for (Register register : Register.values()) {
            all.put(register, Chip.most(register));
        }
        rows.add(Tunes.row(all));
        // 0, which is not the same as leaving the register out
        Map<Register, Integer> none = new java.util.EnumMap<>(Register.class);
        for (Register register : Register.values()) {
            none.put(register, 0);
        }
        rows.add(Tunes.row(none));
        rows.add(new Row(Map.of(Register.R8, 15), Map.of(
                Timer.A, Lists.start(Tunes.setting(Register.R8), square, Tunes.retune(Prescaler.BY_4, 122, true, true), false, Map.of()),
                Timer.D, Lists.start(Tunes.setting(Register.R10), drum, Tunes.retune(Prescaler.BY_200, 0, false, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()));
        rows.add(new Row(Map.of(), Map.of(
                Timer.B, Lists.start(Tunes.setting(Register.R13), buzzer, Tunes.retune(Prescaler.BY_50, 1, true, false), true, Map.of()),
                Timer.C, Lists.start(Tunes.setting(Register.R9), square, Tunes.retune(Prescaler.BY_10, 3, false, false), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()));
        rows.add(new Row(Map.of(), Map.of(
                Timer.A, Tunes.bend(Prescaler.BY_4, 118),
                Timer.D, Tunes.retune(Prescaler.BY_100, 7, true, true)), Set.of(), Map.of(), Set.of(), Set.of()));
        rows.add(new Row(Map.of(Register.R8, 12), Map.of(
                Timer.A, Tunes.STOP, Timer.B, Tunes.STOP,
                Timer.C, Tunes.STOP, Timer.D, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()));
        Tune tune = Lists.tune("every shape", "a test", "TextTest", 50, Tunes.repeating(rows, 1));
        Tune once = Lists.tune("plays once", "", "", 60, Tunes.once(List.of(Tunes.row(Map.of(Register.R7, 63)), Tunes.EMPTY)));
        Multi multi = new Multi(List.of(tune, once));

        String text = Text.write(multi);
        assertEquals(multi, Text.read(text), "the multi does not read back");
        assertEquals(text, Text.write(Text.read(text)), "the text does not write back");
    }

    @Test
    void aTextOfAnotherFormatOrVersionIsTurnedAway() {
        assertEquals("a tree of ymxr, and this reads ymxs",
                assertThrows(IllegalArgumentException.class, () -> Text.read(
                        "{\"format\":\"ymxr\",\"version\":15,\"tunes\":[]}")).getMessage());
        assertEquals("version 18, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15,"
                + " 16 or 17", assertThrows(IllegalArgumentException.class, () -> Text.read(
                        "{\"format\":\"ymxs\",\"version\":18,\"tunes\":[]}")).getMessage());
    }

    /** The rows of a source are arrays where they have two or three values,
     *  and numbers where they have one (json.md 4.2). Both read back as they
     *  were. */
    @Test
    void aSourceOfSeveralValuesARowCrossesTheForm() {
        String text = """
                {"format":"ymxs","version":4,"tunes":[{"title":"","composer":"",
                "writer":"t","rate":50,"rows":2,"repeat":0,
                "sources":[{"name":"a sweep","repeat":0,
                "values":[[46,1,15],[32,1,13]]},
                {"name":"square","repeat":0,"values":[13,0]}],
                "registers":{"r7":[56,-1]},
                "timerA":{"shape":[0,-1],"target":[17,-1],"source":[1,-1],
                "prescaler":[50,-1],"count":[60,-1],"timerReset":[1,-1],
                "placeReset":[1,-1]},
                "timerB":{"shape":[0,-1],"target":[9,-1],"source":[2,-1],
                "prescaler":[50,-1],"count":[80,-1],"timerReset":[1,-1],
                "placeReset":[1,-1]}}]}""";
        Multi multi = Text.read(text);
        Tune tune = multi.tunes().get(0);
        List<Source> sources = tune.sources();
        assertEquals(3, Tunes.columns(sources.get(0)), "the sweep is three values a row");
        assertEquals(List.of(List.of(46, 1, 15), List.of(32, 1, 13)),
                sources.get(0).table().rows(), "the rows read as they are written");
        assertEquals(1, Tunes.columns(sources.get(1)), "the square is one value a row");
        assertEquals(multi, Text.read(Text.write(multi)), "the form crosses both ways");
        String written = Text.write(multi).replaceAll("\\s+", " ");
        assertTrue(written.contains("[[46,1,15],[32,1,13]]"),
                "a row of several values writes as an array: " + written);
        assertTrue(written.contains("\"values\": [13,0]"),
                "a row of one value writes as a number: " + written);
    }

    /** A file of version 3 can only have sources with one value a row and
     *  targets 0 to 13. Anything else is an error of the form (json.md 2.4).
     */
    @Test
    void aFileOfVersion3IsRead() {
        String three = """
                {"format":"ymxs","version":3,"tunes":[{"title":"","composer":"",
                "writer":"t","rate":50,"rows":2,"repeat":0,
                "sources":[{"name":"square","repeat":0,"values":[13,0]}],
                "registers":{"r7":[56,-1]},
                "timerA":{"shape":[0,-1],"target":[8,-1],"source":[1,-1],
                "prescaler":[50,-1],"count":[60,-1],"timerReset":[1,-1],
                "placeReset":[1,-1]}}]}""";
        Multi read = Text.read(three);
        assertEquals(1, Tunes.columns(read.tunes().get(0).sources().get(0)),
                "a source of version 3 is one value a row");
        assertTrue(Text.write(read).contains("\"version\": " + Json.ONE_COLUMN),
                "a writer writes version 15: " + Text.write(read));
        String wide = three.replace("\"values\":[13,0]", "\"values\":[[13,1],[0,1]]")
                .replace("\"target\":[8,-1]", "\"target\":[14,-1]");
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(wide)).getMessage());
        assertTrue(said.contains("version 3 has one value a row"), said);
        String target = three.replace("\"target\":[8,-1]", "\"target\":[14,-1]");
        String on = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(target)).getMessage());
        assertTrue(on.contains("target 14, and version 3 reaches 0 to 13"), on);
        String later = three.replace("\"version\":3", "\"version\":18");
        String other = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(later)).getMessage());
        assertEquals("version 18, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15,"
                + " 16 or 17", other);
    }

    /** {@code deferred} came with version 5. In a file of version 4 the
     *  column is skipped, and no start is deferred. In a file of version 5 a
     *  start needs it (json.md 2.4, 6.8). */
    @Test
    void theDeferralIsAColumnOfThisVersion() {
        String four = """
                {"format":"ymxs","version":4,"tunes":[{"title":"","composer":"",
                "writer":"t","rate":50,"rows":2,"repeat":0,
                "sources":[{"name":"square","repeat":0,"values":[13,0]}],
                "registers":{"r7":[56,-1]},
                "timerA":{"shape":[0,0],"target":[8,8],"source":[1,1],
                "prescaler":[50,50],"count":[60,60],"timerReset":[1,0],
                "placeReset":[1,0],"deferred":[1,1]}}]}""";
        Tune tune = Text.read(four).tunes().get(0);
        assertFalse(deferred(tune, 0) || deferred(tune, 1),
                "a start of version 4 reads with its deferral clear");
        Tune five = Text.read(four.replace("\"version\":4", "\"version\":5")).tunes().get(0);
        assertTrue(deferred(five, 1), "a start of version 5 reads its deferral");
        String without = four.replace("\"version\":4", "\"version\":5")
                .replace(",\"deferred\":[1,1]", "");
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(without)).getMessage());
        assertTrue(said.contains("Timer A has no \"deferred\" column"), said);
    }

    /** Whether the start on Timer A in row {@code at} is deferred. */
    private static boolean deferred(Tune tune, int at) {
        return start(tune, at).deferred();
    }

    /** The start on Timer A in row {@code at}. */
    private static Start start(Tune tune, int at) {
        if (!(tune.table().rows().get(at).operations().get(Timer.A) instanceof Start start)) {
            throw new AssertionError("row " + at + " starts Timer A");
        }
        return start;
    }

    /** A source with rows of different lengths is an error of the form. So is
     *  a source with another number of values than its target, up to version
     *  12, reported when the start is read (json.md 8.1). In the current
     *  version the second is an error of the structure (SPEC.md 1.11). */
    @Test
    void aSourceOfTwoShapesIsTurnedAway() {
        String mixed = """
                {"format":"ymxs","version":4,"tunes":[{"title":"","composer":"",
                "writer":"t","rate":50,"rows":1,"repeat":0,
                "sources":[{"name":"mixed","repeat":0,"values":[13,[12,1]]}],
                "registers":{"r0":[1]}}]}""";
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(mixed)).getMessage());
        assertTrue(said.contains("has rows of 1 and of 2 values"), said);
        String wide = """
                {"format":"ymxs","version":4,"tunes":[{"title":"","composer":"",
                "writer":"t","rate":50,"rows":1,"repeat":0,
                "sources":[{"name":"pair","repeat":0,"values":[[12,1]]}],
                "registers":{"r7":[56]},
                "timerA":{"shape":[0],"target":[17],"source":[1],
                "prescaler":[50],"count":[60],"timerReset":[1],"placeReset":[1]}}]}""";
        String pair = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(wide)).getMessage());
        assertEquals("a source of 2 values a row on setVoiceA, which reads 3", pair);
        String thirteen = THIRTEEN.replace("\"values\":[13,0]", "\"values\":[[13,1],[0,1]]");
        assertEquals("tune 1: row 0: Timer A: a source of 2 values a row on setR8, which"
                + " reads 1", wrong(thirteen));
    }

    @Test
    void aColumnShorterThanTheTuneIsTurnedAway() {
        String text = """
                {"format":"ymxs","version":4,"tunes":[{"title":"","composer":"",
                 "writer":"","rate":50,"rows":4,"repeat":null,"sources":[],
                 "registers":{"r0":[1,2]}}]}""";
        IllegalArgumentException no = assertThrows(IllegalArgumentException.class,
                () -> Text.read(text));
        String said = String.valueOf(no.getMessage());
        assertTrue(said.contains("r0 is 2 values long, and the tune has 4 rows"), said);
    }

    @Test
    void aTuneIsWrittenColumnByColumn() {
        Tune tune = Lists.tune("a tune", "", "", 50, Tunes.repeating(List.of(
                Tunes.row(Map.of(Register.R0, 1)), Tunes.EMPTY,
                Tunes.row(Map.of(Register.R0, 3))), 0));
        String text = Text.write(Tunes.multi(tune));
        assertTrue(text.contains("\"rows\": 3"), text);
        assertTrue(text.contains("\"r0\": [1,-1,3]"),
                "a column is one value a row, and -1 where the row sets none");
        assertTrue(!text.contains("\"r1\""), "a register no row sets has no column");
        assertEquals(Tunes.multi(tune), Text.read(text));
    }

    @Test
    void aTimerIsAStructureOfItsOwn() {
        Source square = Tunes.repeating("square", List.of(15, 0), 0);
        Tune tune = Lists.tune("", "", "", 50, Tunes.repeating(List.of(
                new Row(Map.of(), Map.of(
                        Timer.A, Lists.start(Tunes.setting(Register.R8), square, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of()),
                        Timer.D, Lists.start(Tunes.setting(Register.R9), square, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of())), 0));
        String text = Text.write(Tunes.multi(tune));
        assertTrue(text.contains("\"timerA\""), "Timer A is timerA");
        assertTrue(text.contains("\"timerD\""), "Timer D is timerD");
        assertTrue(!text.contains("\"timerB\""), "a timer no row uses has no columns");
        assertTrue(text.contains("\"source\": [1,-1]"), text);
        assertTrue(text.contains("\"stop\": [-1,1]"), text);
        assertEquals(Tunes.multi(tune), Text.read(text),
                "and one row may act on more than one timer");
    }

    @Test
    void aTextOfTheShapeThisNoLongerWritesIsAnError() {
        String text = """
                {"format":"ymxs","version":4,"tunes":[{"title":"","composer":"",
                 "writer":"","rate":50,"rows":1,"repeat":null,"sources":[],
                 "registers":[{"row":0,"r0":1}],"effects":[]}]}""";
        IllegalArgumentException no = assertThrows(IllegalArgumentException.class,
                () -> Text.read(text));
        assertTrue(String.valueOf(no.getMessage()).contains("registers is an array"),
                String.valueOf(no.getMessage()));
    }

    @Test
    void aTuneOfOneRowStatesItsRepeat() {
        Tune tune = Lists.tune("", "", "", 50, new Table<>(List.of(Tunes.EMPTY), OptionalInt.of(0)));
        assertEquals(OptionalInt.of(0),
                Tunes.tune(Text.read(Text.write(Tunes.multi(tune))), 1).table().repeat());
    }

    // ----------------------------------------- transformations, version 7

    /** The transformations of a tune that a test builds are in the order in
     *  which the rows first use them: by row, then Timers A to D, then the
     *  registers of a mapping. The same entries under another name are
     *  another transformation. JSON has them in the order of the tune, and
     *  {@code mapping} has a column for each register whose part some row
     *  sets (json.md 3.4, 6.7). */
    @Test
    void theTransformationsAreWrittenInTheOrderOfTheList() {
        Transformation ten = new Transformation("ten", Fade.volumes(10).entries());
        Source square = Tunes.repeating("square", List.of(15, 0), 0);
        Tune tune = Lists.tune("", "", "t", 50, Tunes.repeating(List.of(
                new Row(Map.of(), Map.of(
                        Timer.B, Lists.start(Tunes.setting(Register.R9), square,
                                Tunes.retune(Prescaler.BY_200, 192, true, true), false,
                                Lists.through(Register.R9, Fade.volumes(5))),
                        Timer.A, Fade.voice(Fade.NOTE, Fade.volume(10))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.on(
                        new YMXS.SetVoice(Voice.A, false), null, Fade.volumes(3),
                        Fade.volumes(5)))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.on(
                        new YMXS.SetVoice(Voice.A, false), null, null, ten))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Fade.volume(10))), Set.of(),
                        Map.of(), Set.of(), Set.of())), 0));
        assertEquals(List.of(Fade.volumes(10), Fade.volumes(5), Fade.volumes(3), ten),
                tune.transformations());
        String text = Text.write(Tunes.multi(tune));
        String flat = text.replaceAll("\\s+", " ");
        List<String> names = new ArrayList<>();
        java.util.regex.Matcher name = java.util.regex.Pattern
                .compile("\\{\"name\": \"([^\"]*)\", \"entries\"").matcher(text);
        while (name.find()) {
            names.add(name.group(1));
        }
        assertEquals(List.of("V10", "V5", "V3", "ten"), names, text);
        assertTrue(flat.contains("\"mapping\": { \"r0\": [-1,0,0,-1], \"r1\": [-1,3,0,-1],"
                + " \"r8\": [1,2,4,1] }"), flat);
        assertTrue(flat.contains("\"mapping\": { \"r9\": [2,-3] }"), flat);
        assertEquals(Tunes.multi(tune), Text.read(text), "the form crosses both ways");
    }

    /** A table of 16 entries and one of 256 with the same name are two
     *  transformations, and the file has both (SPEC.md 3.6.1, json.md 3.8).
     */
    @Test
    void aTableOf16EntriesAndOneOf256OfOneNameAreTwoTransformations() {
        List<Integer> entries = new ArrayList<>();
        for (int key = 0; key < 256; key++) {
            entries.add(key / 16);
        }
        Transformation long256 = new Transformation("V15", entries);
        Transformation short16 = Fade.volumes(15);
        Source square = Tunes.repeating("square", List.of(15, 0), 0);
        Tune tune = Lists.tune("", "", "t", 50, Tunes.repeating(List.of(
                new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8),
                        square, Tunes.retune(Prescaler.BY_200, 192, true, true), false,
                        Lists.through(Register.R8, short16))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Lists.through(Register.R8,
                        long256))), Set.of(), Map.of(), Set.of(), Set.of())), 0));
        assertEquals(List.of(short16, long256), tune.transformations());
        String text = Text.write(Tunes.multi(tune));
        assertTrue(text.replaceAll("\\s+", " ").contains("\"mapping\": { \"r8\": [1,2] }"),
                text);
        assertEquals(Tunes.multi(tune), Text.read(text), "the two cross both ways");
    }

    /** The fade of SPEC.md 3.6.6: sixteen changes of the part of R8, from V15
     *  to V0. The mapping has one key on each line, and its column 20 values
     *  on each line (json.md 9.3, 9.6). */
    @Test
    void aFadeOfSixteenRemapsCrossesTheForm() {
        Tune fade = Fade.tune();
        String text = Text.write(Tunes.multi(fade));
        assertEquals(Tunes.multi(fade), Text.read(text), "the fade reads back");
        assertEquals(text, Text.write(Text.read(text)), "and writes back as it was");
        List<Transformation> listed = new ArrayList<>();
        for (int n = 15; n >= 0; n--) {
            listed.add(Fade.volumes(n));
        }
        assertEquals(listed, fade.transformations(), "V15 is 1, and V0 is 16");
        assertTrue(text.contains("\"stop\": [-22,1]"), text);
        StringBuilder mapping = new StringBuilder("\"mapping\": {\n          \"r8\": [-1");
        for (int n = 1; n <= 16; n++) {
            mapping.append(',').append(n);
        }
        mapping.append(",-6]\n        },\n");
        assertTrue(text.contains(mapping), text);
        assertTrue(text.contains("{\"name\": \"V15\", \"entries\": [0,1,2,3,"), text);
    }

    /** A start of setVoiceA with a transformation for only the volume: R8 has
     *  V5, and R0 and R1 keep the identity (SPEC.md 3.6.6). */
    @Test
    void aStartMapsTheVolumeOfAVoiceAlone() {
        Tune wide = Fade.wide();
        String flat = Text.write(Tunes.multi(wide)).replaceAll("\\s+", " ");
        assertTrue(flat.contains("\"target\": [17,-1]"), flat);
        assertTrue(flat.contains("\"mapping\": { \"r8\": [1,-1] }"), flat);
        assertTrue(flat.contains("\"values\": [[28,1,15],[214,0,12]]"), flat);
        assertEquals(Tunes.multi(wide), Text.read(Text.write(Tunes.multi(wide))));
    }

    /** The layout of a tune with a transformation, a start that uses it and a
     *  change of the mapping (json.md 9). A transformation is on one line,
     *  except that its entries continue on a new line after every 20. The
     *  mapping has one key on each line. Only the columns that some row sets
     *  are there. */
    @Test
    void theEmitterLaysATransformationOutTwentyEntriesALine() {
        List<Integer> entries = new ArrayList<>();
        for (int key = 0; key < 256; key++) {
            entries.add(key / 16);
        }
        Transformation levels = new Transformation("levels", entries);
        Tune tune = Lists.tune("keys", "", "TextTest", 50, Tunes.once(List.of(
                new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), Tunes.repeating("keys", List.of(0, 31), 0), Tunes.retune(Prescaler.BY_200, 192, true, true), false, Lists.through(Register.R8, levels))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.remap(Map.of(Register.R8,
                        Tunes.IDENTITY))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()))));
        String expected = """
                {
                  "format": "ymxs",
                  "version": 15,
                  "tunes": [
                    {
                      "title": "keys",
                      "composer": "",
                      "writer": "TextTest",
                      "rate": 50,
                      "rows": 3,
                      "repeat": null,
                      "sources": [
                        {"name": "keys", "repeat": 0, "values": [0,31]}
                      ],
                      "transformations": [
                        {"name": "levels", "entries": [0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,1,1,1,1,
                            1,1,1,1,1,1,1,1,1,1,1,1,2,2,2,2,2,2,2,2,
                            2,2,2,2,2,2,2,2,3,3,3,3,3,3,3,3,3,3,3,3,
                            3,3,3,3,4,4,4,4,4,4,4,4,4,4,4,4,4,4,4,4,
                            5,5,5,5,5,5,5,5,5,5,5,5,5,5,5,5,6,6,6,6,
                            6,6,6,6,6,6,6,6,6,6,6,6,7,7,7,7,7,7,7,7,
                            7,7,7,7,7,7,7,7,8,8,8,8,8,8,8,8,8,8,8,8,
                            8,8,8,8,9,9,9,9,9,9,9,9,9,9,9,9,9,9,9,9,
                            10,10,10,10,10,10,10,10,10,10,10,10,10,10,10,10,11,11,11,11,
                            11,11,11,11,11,11,11,11,11,11,11,11,12,12,12,12,12,12,12,12,
                            12,12,12,12,12,12,12,12,13,13,13,13,13,13,13,13,13,13,13,13,
                            13,13,13,13,14,14,14,14,14,14,14,14,14,14,14,14,14,14,14,14,
                            15,15,15,15,15,15,15,15,15,15,15,15,15,15,15,15]}
                      ],
                      "registers": {},
                      "timerA": {
                        "source": [1,-2],
                        "target": [8,-2],
                        "prescaler": [200,-2],
                        "count": [192,-2],
                        "timerReset": [1,-2],
                        "placeReset": [1,-2],
                        "mapping": {
                          "r8": [1,0,-1]
                        },
                        "first": [0,-2],
                        "last": [1,-2],
                        "stop": [-2,1]
                      }
                    }
                  ]
                }
                """;
        assertEquals(expected, Text.write(Tunes.multi(tune)));
        assertEquals(Tunes.multi(tune), Text.read(expected), "the text reads back");
    }

    /** A row can set a part to the identity. The file has it as 0 (json.md
     *  6.7). */
    @Test
    void aPartOfTheIdentityIsWritten0() {
        Source square = Tunes.repeating("square", List.of(15, 0), 0);
        Tune tune = Lists.tune("", "", "t", 50, Tunes.repeating(List.of(new Row(Map.of(),
                Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), square,
                        Tunes.retune(Prescaler.BY_200, 192, true, true), false,
                        Map.of(Register.R8, Tunes.IDENTITY))), Set.of(), Map.of(), Set.of(), Set.of())), 0));
        String text = Text.write(Tunes.multi(tune));
        assertTrue(text.replaceAll("\\s+", " ").contains("\"mapping\": { \"r8\": [0] }"), text);
        assertTrue(text.contains("\"transformations\": []"), text);
        assertEquals(Map.of(Register.R8, Tunes.IDENTITY),
                start(Text.read(text).tunes().get(0), 0).change().mapping());
    }

    /** 256 entries as a JSON array, where entry k is k / 2. */
    private static String half() {
        List<String> entries = new ArrayList<>();
        for (int key = 0; key < 256; key++) {
            entries.add(String.valueOf(key / 2));
        }
        return "[" + String.join(",", entries) + "]";
    }

    /** A tune of version 7 with a start on setR8 with transformation 1, and a
     *  remap to the identity. */
    private static final String SEVEN = """
            {"format":"ymxs","version":7,"tunes":[{"title":"","composer":"",
            "writer":"t","rate":50,"rows":2,"repeat":0,
            "sources":[{"name":"square","repeat":0,"values":[13,0]}],
            "transformations":[{"name":"half","entries":HALF}],
            "registers":{"r7":[56,-1]},
            "timerA":{"shape":[0,3],"target":[8,-1],"source":[1,-1],
            "prescaler":[50,-1],"count":[60,-1],"timerReset":[1,-1],
            "placeReset":[1,-1],"deferred":[0,-1],"mapping":[[1],0]}}]}"""
            .replace("HALF", half());

    /** The error of {@code text}. */
    private static String wrong(String text) {
        return String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(text)).getMessage());
    }

    /** The mappings of version 7 (json.md 2.4). In a start, part i is for
     *  register i of its target, and a mapping of 0 is the identity for all
     *  of them. In a remap, part i is for register i of the target of every
     *  start on its timer. A remap on a timer without starts is dropped. */
    @Test
    void aTuneOfVersion7ReadsItsMappings() {
        Tune tune = Text.read(SEVEN).tunes().get(0);
        Transformation half = tune.transformations().get(0);
        assertEquals("half", half.name());
        assertEquals(Map.of(Register.R8, 1), start(tune, 0).change().mapping());
        assertEquals(Tunes.remap(Map.of(Register.R8, Tunes.IDENTITY)),
                Tunes.rows(tune).get(1).operations().get(Timer.A));
        String timerB = SEVEN.replace("}}]}", "},\"timerB\":{\"shape\":[0,3],"
                + "\"target\":[9,-1],\"source\":[1,-1],\"prescaler\":[50,-1],"
                + "\"count\":[60,-1],\"timerReset\":[1,-1],\"placeReset\":[1,-1],"
                + "\"deferred\":[0,-1],\"mapping\":[0,[1]]}}]}");
        assertEquals(Tunes.remap(Map.of(Register.R9, 1)),
                Tunes.rows(Text.read(timerB).tunes().get(0)).get(1).operations().get(Timer.B),
                "a remap on setR9");
        String idle = SEVEN.replace("}}]}", "},\"timerB\":{\"shape\":[-1,3],"
                + "\"mapping\":[-1,[1]]}}]}");
        assertEquals(null,
                Tunes.rows(Text.read(idle).tunes().get(0)).get(1).operations().get(Timer.B),
                "a remap on a timer of no start");
        assertEquals("row 1: Timer A: a mapping of 2 parts on setR8, which reads 1",
                wrong(SEVEN.replace("[[1],0]", "[[1],[1,1]]")),
                "a remap of another number of parts than the target of a start reads");
        assertEquals("row 0: Timer A: a mapping of 3 parts on setR8, which reads 1",
                wrong(SEVEN.replace("[[1],0]", "[[1,0,0],[1,1]]")),
                "the start before the remap");
    }

    /** The errors of json.md 8.1 that came with version 7, in the order of
     *  json.md 7.1 steps 6 and 8. */
    @Test
    void eachErrorOfATransformationOrAMappingIsItsLine() {
        assertEquals("transformations is null, and this form requires an array",
                wrong(SEVEN.replaceAll("\"transformations\":\\[.*?\\]}\\],", "")));
        assertEquals("transformations is {}, and this form requires an array",
                wrong(SEVEN.replaceAll("\"transformations\":\\[.*?\\]}\\]",
                        "\"transformations\":{}")));
        assertEquals("entries is null, and this form requires an array",
                wrong(SEVEN.replaceAll("\\[\\{\"name\":\"half\",\"entries\":\\[.*?\\]}\\]",
                        "[5]")));
        assertEquals("name is null, and this form requires a text",
                wrong(SEVEN.replace("{\"name\":\"half\",\"entries\":",
                        "{\"entries\":").replace("[0,0,1,1,", "[0,\"x\",1,1,")));
        assertEquals("half at entry 1 is \"x\", and this form requires a whole number",
                wrong(SEVEN.replace("[0,0,1,1,", "[0,\"x\",1,1,")));
        assertEquals("half at entry 2 is 1.5, and this form requires a whole number",
                wrong(SEVEN.replace("[0,0,1,1,", "[0,0,1.5,1,")));
        assertEquals("square at row 1 is \"x\", and this form requires a whole number",
                wrong(SEVEN.replace("[13,0]", "[13,\"x\"]")
                        .replace("[0,0,1,1,", "[0,\"x\",1,1,")),
                "the sources are read before the transformations");
        assertEquals("Timer A has no \"mapping\" column",
                wrong(SEVEN.replace(",\"mapping\":[[1],0]", "")));
        assertEquals("Timer A has no \"deferred\" column",
                wrong(SEVEN.replace(",\"deferred\":[0,-1]", "")
                        .replace("[[1],0]", "[5,0]")),
                "a start reads deferred before mapping");
        assertEquals("Timer A's mapping is 5, and this form requires a column",
                wrong(SEVEN.replace("[[1],0]", "5")));
        assertEquals("Timer A's mapping is 1 values long, and the tune has 2 rows",
                wrong(SEVEN.replace("[[1],0]", "[[1]]")));
        assertEquals("Timer A's mapping at row 0 is 5, and this form requires 0 or an"
                + " array of whole numbers", wrong(SEVEN.replace("[[1],0]", "[5,0]")));
        assertEquals("Timer A's mapping at row 1 is -1, and this form requires 0 or an"
                + " array of whole numbers", wrong(SEVEN.replace("[[1],0]", "[[1],-1]")));
        assertEquals("Timer A's mapping at row 0 is [0,\"x\"], and this form requires 0 or"
                + " an array of whole numbers",
                wrong(SEVEN.replace("[[1],0]", "[[0,\"x\"],0]")));
        assertEquals("Timer A's mapping at row 0 is [0,0], and a mapping of the identity in"
                + " every part is 0", wrong(SEVEN.replace("[[1],0]", "[[0,0],0]")));
        assertEquals("Timer A's mapping at row 0 is [], and a mapping of the identity in"
                + " every part is 0", wrong(SEVEN.replace("[[1],0]", "[[],0]")));
        assertEquals("Timer A's mapping at row 1 is [0], and a mapping of the identity in"
                + " every part is 0", wrong(SEVEN.replace("[[1],0]", "[[1],[0]]")),
                "a remap reads its mapping as a start does");
        assertEquals("row 0 maps through transformation 2, and the tune has 1",
                wrong(SEVEN.replace("[[1],0]", "[[0,2,-1],0]")));
        assertEquals("row 0 maps through transformation -1, and the tune has 1",
                wrong(SEVEN.replace("[[1],0]", "[[0,-1,2],0]")),
                "the elements are read in order");
        assertEquals("row 1 sets shape 4 on Timer A, and a shape is -1, 0, 1, 2 or 3",
                wrong(SEVEN.replace("\"shape\":[0,3]", "\"shape\":[0,4]")));
    }

    /** A transformation that no row uses is an error of the form, reported
     *  after a source that no row starts (json.md 6.9, 8.1). */
    @Test
    void anUnusedTransformationIsAnErrorAfterTheUnstartedSources() {
        String unused = SEVEN.replace("{\"name\":\"half\",\"entries\":" + half() + "}",
                "{\"name\":\"half\",\"entries\":" + half() + "},"
                        + "{\"name\":\"spare\",\"entries\":" + half() + "}");
        assertEquals("transformation 2, spare, is used by no row, and a transformation a"
                + " tune does not map through is dropped where this form is read",
                wrong(unused));
        String both = unused.replace("\"values\":[13,0]}",
                "\"values\":[13,0]},{\"name\":\"rest\",\"values\":[0]}");
        assertEquals("source 2, rest, is started by no row, and a source a tune does not run"
                + " is dropped where this form is read\n"
                + "transformation 2, spare, is used by no row, and a transformation a tune"
                + " does not map through is dropped where this form is read", wrong(both));
    }

    /**
     * A line feed or a carriage return in a name is written as {@code \n} or
     * {@code \r}, so that a message is always one line (json.md 8.1, 8.3).
     * JSON writes them in the same way, so {@code name} below is the name
     * both in the file and in the message.
     */
    @Test
    void aNameWithALineFeedOrACarriageReturnIsOneLine() {
        for (String name : List.of("a\\nb", "a\\rb")) {
            String named = SEVEN.replace("\"name\":\"half\"", "\"name\":\"" + name + "\"");
            assertEquals(name.replace("\\n", "\n").replace("\\r", "\r"),
                    Text.read(named).tunes().get(0).transformations().get(0).name(),
                    "the name read has the character itself");
            assertEquals("tune 1: transformation 1, " + name + ": the transformation has 0"
                    + " entries, and a transformation has 1 to 256",
                    wrong(named.replace("\"entries\":" + half(), "\"entries\":[]")));
            assertEquals(name + " at entry 0 is \"x\", and this form requires a whole number",
                    wrong(named.replace("\"entries\":" + half(), "\"entries\":[\"x\"]")));
            assertEquals("source 2, " + name + ", is started by no row, and a source a tune"
                    + " does not run is dropped where this form is read",
                    wrong(SEVEN.replace("\"values\":[13,0]}", "\"values\":[13,0]},{\"name\":\""
                            + name + "\",\"values\":[0]}")));
            assertEquals("transformation 2, " + name + ", is used by no row, and a"
                    + " transformation a tune does not map through is dropped where this form"
                    + " is read", wrong(SEVEN.replace("\"entries\":" + half() + "}",
                            "\"entries\":" + half() + "},{\"name\":\"" + name
                                    + "\",\"entries\":[0]}")));
            String source = SEVEN.replace("\"name\":\"square\"", "\"name\":\"" + name + "\"");
            assertEquals(name + " at row 1 is \"x\", and this form requires a whole number",
                    wrong(source.replace("[13,0]", "[13,\"x\"]")));
            assertEquals("a row of 4 values in source " + name + ", and a row is a number or"
                    + " two or three values", wrong(source.replace("[13,0]", "[13,[0,1,2,3]]")));
            assertEquals("source " + name + " has rows of 1 and of 2 values, and a source has"
                    + " one shape", wrong(source.replace("[13,0]", "[13,[0,1]]")));
            assertEquals("source " + name + " has a row of several values, and version 3 has"
                    + " one value a row", wrong(source.replace("\"version\":7", "\"version\":3")
                            .replace("[13,0]", "[13,[0,1]]")));
        }
    }

    /** A message has a value as it is in the file (json.md 8.1). The library
     *  alone would write {@code 1e1} as {@code 10.0}, {@code 1.50} as
     *  {@code 1.5} and {@code -0} as {@code 0}. The keys of an object are in
     *  the order of the file. Where a key comes twice, the last value is at
     *  the place of the first. */
    @Test
    void aValueInALineIsWrittenAsTheFileWritesIt() {
        String requires = ", and this form requires 0 or an array of whole numbers";
        assertEquals("Timer A's mapping at row 0 is [1,1e1,1.50,2E-3,-0.0]" + requires,
                wrong(SEVEN.replace("[[1],0]", "[[1, 1e1, 1.50, 2E-3, -0.0],0]")));
        assertEquals("Timer A's mapping at row 1 is [-0,0], and a mapping of the identity in"
                + " every part is 0", wrong(SEVEN.replace("[[1],0]", "[[1],[-0,0]]")));
        assertEquals("Timer A's mapping at row 0 is {\"b\":2.0,\"a\":[-0]}" + requires,
                wrong(SEVEN.replace("[[1],0]", "[{\"b\":1,\"a\":[-0],\"b\":2.0},0]")));
        assertEquals("Timer A's count at row 0 is 6e1, and this form requires a whole"
                + " number", wrong(SEVEN.replace("\"count\":[60,-1]", "\"count\":[6e1,-1]")));
        assertEquals("repeat is 1E+0, and this form requires a row number or null",
                wrong(SEVEN.replace("\"repeat\":0,", "\"repeat\":1E+0,")));
        assertEquals(Text.read(SEVEN), Text.read(SEVEN.replace("\"repeat\":0,",
                "\"repeat\":-0,")), "-0 is the whole number 0 (json.md 1.4)");
    }

    /** A reader accepts any number of entries, also 0. A wrong number is an
     *  error of the structure, with the number of the transformation (SPEC.md
     *  1.12, json.md 3.7, 8.3). */
    @Test
    void aTransformationOf0Or257EntriesIsAnErrorOfTheStructure() {
        assertEquals("tune 1: transformation 1, half: the transformation has 257 entries, and a"
                + " transformation has 1 to 256",
                wrong(SEVEN.replace("[0,0,1,1,", "[0,0,0,1,1,")));
        assertEquals("tune 1: transformation 1, half: the transformation has 0 entries, and a"
                + " transformation has 1 to 256",
                wrong(SEVEN.replace("\"entries\":" + half(), "\"entries\":[]")));
        Tune short255 = Text.read(SEVEN.replace("[0,0,1,1,", "[0,1,1,")).tunes().get(0);
        assertEquals(255, short255.transformations().get(0).entries().size(),
                "255 entries is a transformation");
    }

    /** With a table of 16 entries the source value 16 is past the last key,
     *  15, which is an error of the structure (SPEC.md 3.6.5). */
    @Test
    void aKeyAboveTheLastKeyOfATableOf16EntriesIsAnErrorOfTheStructure() {
        String sixteen = SEVEN.replace("\"entries\":" + half(),
                "\"entries\":[0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7]");
        assertEquals(16, Text.read(sixteen).tunes().get(0).transformations().get(0)
                .entries().size(), "13 and 0 are keys of 0 to 15");
        assertEquals("tune 1: row 0: Timer A: a source on setR8 whose row 0 is 16, and a key"
                + " is 0 to 15", wrong(sixteen.replace("[13,0]", "[16,0]")));
    }

    /** In a file of version 6 the transformations and the mapping column are
     *  skipped, and every start has the identity for every register of its
     *  target. Shape 3 is an error of the form (json.md 2.4). */
    @Test
    void aFileOfVersion6ReadsAsBefore() {
        String six = SEVEN.replace("\"version\":7", "\"version\":6")
                .replace("\"shape\":[0,3]", "\"shape\":[0,-1]");
        Tune tune = Text.read(six).tunes().get(0);
        assertEquals(Map.of(Register.R8, Tunes.IDENTITY), start(tune, 0).change().mapping());
        assertEquals(List.of(), tune.transformations());
        String bare = six.replaceAll("\"transformations\":\\[.*?\\]}\\],", "")
                .replace(",\"mapping\":[[1],0]", "");
        assertEquals(Text.read(bare), Text.read(six), "the two keys are skipped");
        assertEquals(Text.read(six), Text.read(six.replace("[[1],0]", "\"x\"")
                .replaceAll("\"transformations\":\\[.*?\\]}\\]", "\"transformations\":5")),
                "a mapping of text and transformations of a number are skipped too");
        assertEquals("row 1 sets shape 3 on Timer A, and a shape is -1, 0, 1 or 2",
                wrong(six.replace("\"shape\":[0,-1]", "\"shape\":[0,3]")));
        assertEquals("row 1 sets shape 4 on Timer A, and a shape is -1, 0, 1 or 2",
                wrong(six.replace("\"shape\":[0,-1]", "\"shape\":[0,4]")));
    }

    /** A tune that starts a wave of six rows with a cut of rows 1 to 3,
     *  changes the cut to rows 2 to 5, and stops. */
    static Tune cuts() {
        Source wave = Tunes.repeating("wave", List.of(0, 5, 10, 15, 10, 5), 0);
        return Lists.tune("cut", "", "a test", 50, Tunes.once(List.of(
                new Row(Map.of(), Map.of(Timer.A, Lists.starting(Tunes.setting(Register.R8), wave, Prescaler.BY_4, 100, true, true, false, Map.of(), new Cut(1, 3))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.recut(new Cut(2, 5))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()))));
    }

    /** A tune of three rows that plays once. Timer A starts copy from frame
     *  on setVoiceB with a transformation for the volume, and Timer B a
     *  square, source 1. Each start sets the part of every register of its
     *  target, as a start in version 9 does. */
    static Tune copies() {
        Transformation half = new Transformation("half",
                List.of(0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7));
        Source square = Tunes.repeating("square", List.of(12, 0), 0);
        return Lists.tune("copy", "", "a test", 50, Tunes.once(List.of(
                new Row(Map.of(Register.R2, 100, Register.R3, 1, Register.R9, 15),
                        Map.of(Timer.A, Lists.copying(Tunes.target(18), Prescaler.BY_4, 100,
                                        true, true, false, Lists.on(Tunes.target(18), null,
                                        null, half), new Cut(0, 0)),
                                Timer.B, Lists.start(Tunes.setting(Register.R10), square,
                                        Tunes.retune(Prescaler.BY_4, 150, true, true), false,
                                        Lists.identity(Tunes.setting(Register.R10)))),
                        Set.of(), Map.of(), Set.of(), Set.of()),
                Tunes.row(Map.of(Register.R9, 12)),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP, Timer.B, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()))));
    }

    /** {@link #copies} in version 9, the first one with copy from frame. */
    private static final String NINE = """
            {"format":"ymxs","version":9,"tunes":[{"title":"copy","composer":"",
            "writer":"a test","rate":50,"rows":3,"repeat":null,
            "sources":[{"name":"square","repeat":0,"values":[12,0]}],
            "transformations":[{"name":"half",
            "entries":[0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7]}],
            "registers":{"r2":[100,-1,-1],"r3":[1,-1,-1],"r9":[15,12,-1]},
            "timerA":{"shape":[0,-1,2],"target":[18,-1,-1],"source":[0,-1,-1],
            "prescaler":[4,-1,-1],"count":[100,-1,-1],"timerReset":[1,-1,-1],
            "placeReset":[1,-1,-1],"deferred":[0,-1,-1],"mapping":[[0,0,1],-1,-1],
            "first":[0,-1,-1],"last":[0,-1,-1]},
            "timerB":{"shape":[0,-1,2],"target":[10,-1,-1],"source":[1,-1,-1],
            "prescaler":[4,-1,-1],"count":[150,-1,-1],"timerReset":[1,-1,-1],
            "placeReset":[1,-1,-1],"deferred":[0,-1,-1],"mapping":[0,-1,-1],
            "first":[0,-1,-1],"last":[1,-1,-1]}}]}""";

    /** Copy from frame is source 0 of a start. A file before version 9 cannot
     *  have it (json.md 2.4, 6.1, 8.1). */
    @Test
    void copyFromFrameIsSource0() {
        String text = Text.write(Tunes.multi(copies()));
        assertTrue(text.contains("\"source\": [0,-2],"), text);
        assertTrue(text.contains("\"source\": [1,-2],"), text);
        assertEquals(Tunes.multi(copies()), Text.read(text), "the text reads back");
        assertEquals(Tunes.multi(copies()), Text.read(NINE),
                "a file of version 9 reads into the same structure");
        String eight = NINE.replace("\"version\":9", "\"version\":8");
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(eight)).getMessage());
        assertEquals("row 0 starts source 0, and the tune runs 1", said);
    }

    /** The cut of a start or a change is in the columns {@code first} and
     *  {@code last}. Both are -1 where the row leaves the cut as it is, and a
     *  row cannot set only one of them (json.md 6.1, 6.2, 6.4). */
    @Test
    void aCutAndARecutCrossTheForm() {
        String text = Text.write(Tunes.multi(cuts()));
        assertTrue(text.contains("\"timerReset\": [1,-2],"), text);
        assertTrue(text.contains("\"placeReset\": [1,-2],\n        \"first\": [1,2,-1],\n"
                + "        \"last\": [3,5,-1],\n        \"stop\": [-2,1]\n"), text);
        assertEquals(Tunes.multi(cuts()), Text.read(text), "the text reads back");
        String bare = text.replace(",\n        \"first\": [1,2,-1]", "");
        assertEquals("row 0 sets last on Timer A without first, and a cut is the two"
                + " together", String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Text.read(bare)).getMessage()));
        String half = text.replace("\"last\": [3,5,-1]", "\"last\": [3,-1,-1]");
        assertEquals("row 1 sets first on Timer A without last, and a cut is the two"
                + " together", String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Text.read(half)).getMessage()));
    }

    /** {@code doc/tunes/example.json} in version 7, which has shapes and no
     *  cuts: a start, a retune and a stop. */
    private static final String EXAMPLE_SEVEN = """
            {"format":"ymxs","version":7,"tunes":[{"title":"Four rows, one square",
            "composer":"","writer":"by hand","rate":50,"rows":4,"repeat":0,
            "sources":[{"name":"square 13","repeat":0,"values":[13,0]}],
            "transformations":[],"registers":{"r0":[163,142,251,89],"r1":[2,12,4,2],
            "r2":[238,-1,-1,-1],"r7":[56,48,-1,56],"r8":[-1,-1,-1,12]},
            "timerA":{"shape":[0,1,-1,2],"target":[8,-1,-1,-1],"source":[1,-1,-1,-1],
            "prescaler":[50,50,-1,-1],"count":[60,61,-1,-1],"timerReset":[1,0,-1,-1],
            "placeReset":[1,0,-1,-1],"deferred":[0,-1,-1,-1],
            "mapping":[0,-1,-1,-1]}}]}""";

    /** A file of version 7 has no cuts, so every start plays its whole
     *  source. A start sets every field, and a retune changes the prescaler
     *  and the count. Shape 4 is an error of the form (json.md 2.4, 8.1). */
    @Test
    void aFileOfVersion7ReadsEveryStartUnderTheWholeTable() throws IOException {
        Tune tune = Text.read(EXAMPLE_SEVEN).tunes().get(0);
        assertEquals(new Cut(0, 1), Tunes.cut(tune, start(tune, 0)),
                "the whole table of square 13");
        assertEquals(Text.read(Files.readString(Path.of("doc/tunes/example.json"))),
                Text.read(EXAMPLE_SEVEN),
                "the tune of this version with the cut of its whole table");
        assertEquals(Tunes.retune(Prescaler.BY_50, 61, false, false),
                Tunes.rows(tune).get(1).operations().get(Timer.A),
                "a retune is a change of the prescaler and the count");
        String four = EXAMPLE_SEVEN.replace("\"shape\":[0,1,-1,2]", "\"shape\":[0,4,-1,2]");
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(four)).getMessage());
        assertEquals("row 1 sets shape 4 on Timer A, and a shape is -1, 0, 1, 2 or 3", said);
        String five = EXAMPLE_SEVEN.replace("\"version\":7", "\"version\":12")
                .replace("\"shape\":[0,1,-1,2]", "\"shape\":[0,5,-1,2]")
                .replace("\"mapping\":[0,-1,-1,-1]",
                        "\"mapping\":[0,-1,-1,-1],\"first\":[0,-1,-1,-1],\"last\":[1,-1,-1,-1]");
        String other = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(five)).getMessage());
        assertEquals("row 1 sets shape 5 on Timer A, and a shape is -1, 0, 1, 2, 3 or 4", other);
    }

    // ------------------------- a start, a change and a stop, version 13

    /** A tune of version 13: row 0 starts a square on R8, row 1 changes the
     *  count, and row 2 stops. */
    private static final String THIRTEEN = """
            {"format":"ymxs","version":13,"tunes":[{"title":"","composer":"",
            "writer":"t","rate":50,"rows":3,"repeat":0,
            "sources":[{"name":"square","repeat":0,"values":[13,0]}],
            "transformations":[],"registers":{"r7":[56,-1,-1]},
            "timerA":{"source":[1,-1,-1],"target":[8,-1,-1],"prescaler":[50,-1,-1],
            "count":[60,61,-1],"timerReset":[1,-1,-1],"placeReset":[1,-1,-1],
            "stop":[-1,-1,1]}}]}""";

    /** The tune of {@link #THIRTEEN} with {@code change} in row 1, or without
     *  an operation there where it is null. */
    private static Tune thirteen(@Nullable Operation change) {
        return Lists.tune("", "", "t", 50, Tunes.repeating(List.of(
                new Row(Map.of(Register.R7, 56), Map.of(Timer.A, new Start(
                        Lists.source(Tunes.repeating("square", List.of(13, 0), 0)),
                        Optional.of(Tunes.setting(Register.R8)), false,
                        new Change(Optional.of(Prescaler.BY_50), OptionalInt.of(60),
                                Map.of(), Optional.empty(), true, true))),
                        Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), change == null ? Map.of() : Map.of(Timer.A, change),
                        Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of())), 0));
    }

    /** In version 13 a row is a start where {@code source} is set, a stop
     *  where {@code stop} is 1, a change where any other column is set, and
     *  otherwise leaves the timer as it is. A column that is not in the file
     *  counts as -1 in every row. {@code shape} is an unknown key, and is
     *  skipped (json.md 2.2, 6.1, 6.2). */
    @Test
    void aRowOfVersion13StartsChangesStopsOrLeavesTheTimer() {
        Change count = new Change(Optional.empty(), OptionalInt.of(61), Map.of(),
                Optional.empty(), false, false);
        assertEquals(Tunes.multi(thirteen(count)), Text.read(THIRTEEN));
        assertEquals(THIRTEEN.replaceAll("\\s+", "").replace(",-1,-1]", ",-2]")
                .replace("[-1,-1,1]", "[-2,1]").replace("\"version\":13", "\"version\":15"),
                Text.write(Text.read(THIRTEEN))
                .replaceAll("\\s+", ""), "an emitter emits the columns some row sets, a run"
                + " of two cells of -1 as -2");
        assertEquals(Text.read(THIRTEEN), Text.read(THIRTEEN.replace("\"stop\"",
                "\"shape\":[7,\"x\",null],\"stop\"")), "a reader skips shape");
        assertEquals(Tunes.multi(thirteen(null)), Text.read(THIRTEEN.replace(
                "[60,61,-1]", "[60,-1,-1]")), "a row of -1 in every column");
        Change mapped = new Change(Optional.empty(), OptionalInt.empty(),
                Map.of(Register.R8, Tunes.IDENTITY), Optional.empty(), false, true);
        assertEquals(Tunes.multi(thirteen(mapped)), Text.read(THIRTEEN.replace(
                "[60,61,-1]", "[60,-1,-1]").replace("\"placeReset\":[1,-1,-1]",
                "\"placeReset\":[1,1,-1],\"mapping\":{\"r8\":[-1,0,-1]}")),
                "a change of the part of R8 and the place's reset");
        String said = Text.write(Text.read(THIRTEEN.replace("\"stop\"",
                "\"deferred\":[1,-1,-1],\"stop\"")));
        assertTrue(said.contains("\"deferred\": [1,-2],"), said);
        assertFalse(Text.write(Text.read(THIRTEEN)).contains("deferred"),
                "a column no row sets is absent");
    }

    /** The errors of a timer in version 13. First each column is checked, in
     *  the order of json.md 6.1, and then the row as a whole (json.md 6.4,
     *  8.1). */
    @Test
    void eachErrorOfARowOfVersion13IsItsLine() {
        assertEquals("timerA timerReset at row 1 is 0, and timerReset is 1 or -1",
                wrong(THIRTEEN.replace("\"timerReset\":[1,-1,-1]",
                        "\"timerReset\":[1,0,-1]")));
        assertEquals("timerA deferred at row 0 is 0, and deferred is 1 or -1",
                wrong(THIRTEEN.replace("\"stop\"", "\"deferred\":[0,-1,-1],\"stop\"")));
        assertEquals("timerA stop at row 2 is 2, and stop is 1 or -1",
                wrong(THIRTEEN.replace("[-1,-1,1]", "[-1,-1,2]")));
        assertEquals("timerA placeReset at row 0 is 2, and placeReset is 1 or -1",
                wrong(THIRTEEN.replace("\"placeReset\":[1,-1,-1]",
                        "\"placeReset\":[2,-1,-1]").replace("[-1,-1,1]", "[-1,-1,2]")),
                "the columns are read in order");
        assertEquals("row 2 stops Timer A and sets count, and a stop sets no field",
                wrong(THIRTEEN.replace("[60,61,-1]", "[60,61,5]")));
        assertEquals("row 2 stops Timer A and sets prescaler, and a stop sets no field",
                wrong(THIRTEEN.replace("[60,61,-1]", "[60,61,5]")
                        .replace("[50,-1,-1]", "[50,-1,4]")), "the first in column order");
        assertEquals("row 1 sets target on Timer A without a source, and target is a field"
                + " of a start", wrong(THIRTEEN.replace("[8,-1,-1]", "[8,9,-1]")));
        assertEquals("row 1 sets deferred on Timer A without a source, and deferred is a"
                + " field of a start", wrong(THIRTEEN.replace("\"stop\"",
                        "\"deferred\":[-1,1,-1],\"stop\"")));
        assertEquals("row 0 sets first on Timer A without last, and a cut is the two"
                + " together", wrong(THIRTEEN.replace("\"stop\"",
                        "\"first\":[0,-1,-1],\"stop\"")));
        assertEquals("row 0 sets last on Timer A without first, and a cut is the two"
                + " together", wrong(THIRTEEN.replace("\"stop\"",
                        "\"last\":[1,-1,-1],\"stop\"")));
        assertEquals("target 31, and version 13 reaches 0 to 30",
                wrong(THIRTEEN.replace("[8,-1,-1]", "[31,-1,-1]")));
        assertEquals("tune 1: row 0: Timer A: a source of 1 values a row on syncVoiceA, which"
                + " reads 3", wrong(THIRTEEN.replace("[8,-1,-1]", "[28,-1,-1]")),
                "a target of 28 in a file of this version");
        assertEquals("no prescaler divides by 3: a timer's are 4, 10, 16, 50, 64, 100 and 200",
                wrong(THIRTEEN.replace("[50,-1,-1]", "[50,3,-1]")));
        assertEquals("Timer A's mapping is an array, and this form requires a column a"
                + " register", wrong(THIRTEEN.replace("\"stop\"",
                        "\"mapping\":[-1,5,-1],\"stop\"")));
        assertEquals("Timer A's count is 2 values long, and the tune has 3 rows",
                wrong(THIRTEEN.replace("[60,61,-1]", "[60,61]")));
        assertEquals("Timer A's stop at row 2 is \"x\", and this form requires a whole"
                + " number", wrong(THIRTEEN.replace("[-1,-1,1]", "[-1,-1,\"x\"]")));
    }

    /** The sources and transformations of the file are those of the tune, in
     *  the same order, also where no row uses them. A start and a mapping
     *  select them by number (SPEC.md 1.9, json.md 3.4, 3.5). */
    @Test
    void theListsOfAFileOfVersion13AreTheListsOfTheTune() {
        String listed = THIRTEEN.replace("\"sources\":[", "\"sources\":[{\"name\":\"idle\","
                + "\"values\":[1]},").replace("\"transformations\":[]", "\"transformations\":["
                + "{\"name\":\"spare\",\"entries\":[0]},{\"name\":\"one\",\"entries\":[1]}]")
                .replace("\"source\":[1,-1,-1]", "\"source\":[2,-1,-1]");
        Tune tune = Text.read(listed).tunes().get(0);
        assertEquals(List.of("idle", "square"), tune.sources().stream().map(Source::name)
                .toList());
        assertEquals(List.of("spare", "one"), tune.transformations().stream()
                .map(Transformation::name).toList());
        assertEquals(2, start(tune, 0).source());
        String text = Text.write(Text.read(listed));
        assertEquals(text, Text.write(Text.read(text)), "the lists write back as they read");
        assertTrue(text.contains("{\"name\": \"idle\", \"repeat\": null, \"values\": [1]},"),
                text);
        assertEquals("tune 1: row 0: Timer A: a start of source 3, and the tune has 2",
                wrong(listed.replace("\"source\":[2,-1,-1]", "\"source\":[3,-1,-1]")),
                "a source outside the list is an error of the structure");
        assertEquals("Timer A's source is 4 values long, and the tune has 3 rows",
                wrong(listed.replace("\"source\":[2,-1,-1]", "\"source\":[-2,-1,-1]")),
                "-2 is two cells of -1 (json.md 1.9)");
    }

    /** A start with a target of -1 uses the target that its timer keeps.
     *  Where the timer does not keep one, that is an error of the structure
     *  (SPEC.md 1.7, json.md 6.5). */
    @Test
    void aStartOfTarget1RunsOnTheTargetItsTimerKeeps() {
        String again = THIRTEEN.replace("\"source\":[1,-1,-1]", "\"source\":[1,1,-1]")
                .replace("[60,61,-1]", "[60,-1,-1]");
        Tune tune = Text.read(again).tunes().get(0);
        assertEquals(Optional.empty(), start(tune, 1).target());
        assertEquals(List.of(), Check.of(tune), "the timer keeps setR8");
        assertTrue(Text.write(Text.read(again)).contains("\"target\": [8,-2],"),
                Text.write(Text.read(again)));
        assertEquals("tune 1: row 0: Timer A: a start of no target, and this timer keeps none",
                wrong(THIRTEEN.replace("[8,-1,-1]", "[-1,-1,-1]")));
    }

    /** In the current version {@code mapping} is an object with a column for
     *  each register, {@code r0} to {@code r13}. A cell has the number of a
     *  transformation, 0 for the identity, or -1 where the row leaves the
     *  part as it is. The columns are read after {@code deferred} and before
     *  {@code first}, and another key is skipped. The number of a
     *  transformation that the tune does not have is an error of the
     *  structure (json.md 6.7, 8.1). */
    @Test
    void theMappingIsAnObjectOfAColumnARegister() {
        String mapped = THIRTEEN.replace("\"transformations\":[]",
                "\"transformations\":[{\"name\":\"half\",\"entries\":" + half() + "}]")
                .replace("\"stop\"", "\"mapping\":{\"r8\":[1,0,-1],\"r10\":[-1,1,-1]},"
                        + "\"stop\"");
        Tune tune = Text.read(mapped).tunes().get(0);
        assertEquals(Map.of(Register.R8, 1), start(tune, 0).change().mapping());
        assertEquals(new Change(Optional.empty(), OptionalInt.of(61), Map.of(Register.R8, 0,
                Register.R10, 1), Optional.empty(), false, false),
                Tunes.rows(tune).get(1).operations().get(Timer.A));
        String text = Text.write(Text.read(mapped));
        assertTrue(text.contains("        \"mapping\": {\n          \"r8\": [1,0,-1],\n"
                + "          \"r10\": [-1,1,-1]\n        },\n        \"stop\""), text);
        assertEquals(Text.read(mapped), Text.read(mapped.replace("\"r10\"",
                "\"r14\":[\"x\"],\"r10\"")), "a reader skips r14");
        assertEquals(Text.read(mapped.replace("\"mapping\":{\"r8\":[1,0,-1],"
                + "\"r10\":[-1,1,-1]},", "\"mapping\":{\"r8\":[1,-1,-1]},")),
                Text.read(mapped.replace("[-1,1,-1]", "[-1,-1,-1]").replace("[1,0,-1]",
                        "[1,-1,-1]")), "a column of -1 at a row sets no part there");
        assertEquals("Timer A's mapping is 5, and this form requires a column a register",
                wrong(mapped.replace("{\"r8\":[1,0,-1],\"r10\":[-1,1,-1]}", "5")));
        assertEquals("Timer A's mapping r8 is 5, and this form requires a column",
                wrong(mapped.replace("[1,0,-1]", "5")));
        assertEquals("Timer A's mapping r8 is 2 values long, and the tune has 3 rows",
                wrong(mapped.replace("[1,0,-1]", "[1,0]")));
        assertEquals("Timer A's mapping r10 at row 1 is \"x\", and this form requires a"
                + " whole number", wrong(mapped.replace("[-1,1,-1]", "[-1,\"x\",-1]")));
        assertEquals("Timer A's mapping r8 at row 0 is 1.5, and this form requires a whole"
                + " number", wrong(mapped.replace("[1,0,-1]", "[1.5,0,-1]")
                        .replace("[-1,1,-1]", "[-1,\"x\",-1]")), "the registers in order");
        assertEquals("timerA deferred at row 0 is 0, and deferred is 1 or -1",
                wrong(mapped.replace("[1,0,-1]", "[1.5,0,-1]").replace("\"mapping\"",
                        "\"deferred\":[0,-1,-1],\"mapping\"")), "deferred before mapping");
        assertEquals("tune 1: row 1: Timer A: a mapping through transformation 2, and the tune"
                + " has 1", wrong(mapped.replace("[-1,1,-1]", "[-1,2,-1]")));
        assertEquals("Timer A's mapping r8 is 4 values long, and the tune has 3 rows",
                wrong(mapped.replace("[1,0,-1]", "[-2,0,-1]")), "-2 is two cells of -1");
        assertEquals("row 2 stops Timer A and sets mapping, and a stop sets no field",
                wrong(mapped.replace("[-1,1,-1]", "[-1,1,0]")));
    }

    /** A start without a prescaler or a count uses those that its timer
     *  keeps. Where the timer does not keep one, that is an error of the
     *  structure. So is a change without a field or a reset (SPEC.md 1.11,
     *  json.md 8.3). */
    @Test
    void aStartOfNoCountAndAChangeOfNoFieldAreErrorsOfTheStructure() {
        assertEquals("tune 1: row 0: Timer A: a start of no count, and this timer keeps none",
                wrong(THIRTEEN.replace("[60,61,-1]", "[-1,61,-1]")));
        Tune none = Text.read(THIRTEEN.replace("\"timerReset\":[1,-1,-1]",
                "\"timerReset\":[1,1,-1]").replace("[60,61,-1]", "[60,-1,-1]"))
                .tunes().get(0);
        assertEquals(new Change(Optional.empty(), OptionalInt.empty(), Map.of(),
                Optional.empty(), true, false), Tunes.rows(none).get(1).operations()
                .get(Timer.A), "a change of the timer's reset alone");
        assertEquals("tune 1: row 1: Timer A: a change of no field and no reset: a change"
                + " sets one at least", String.valueOf(assertThrows(
                        IllegalArgumentException.class, () -> Check.must(Tunes.multi(
                                thirteen(new Change(Optional.empty(), OptionalInt.empty(),
                                        Map.of(), Optional.empty(), false, false)))))
                        .getMessage()));
    }

    // ------------------------------------------- runs of -1, json.md 1.9

    /** The text with every run in an array written out: an element -n below
     *  -1 as n elements of -1 (json.md 1.9). */
    static String expanded(String text) {
        java.util.regex.Matcher run = java.util.regex.Pattern
                .compile("([\\[,]\\s*)-(\\d+)(?=\\s*[\\],])").matcher(text);
        StringBuilder out = new StringBuilder();
        while (run.find()) {
            int cells = Integer.parseInt(run.group(2));
            run.appendReplacement(out, run.group(1) + (cells < 2 ? "-" + cells
                    : String.join(",", java.util.Collections.nCopies(cells, "-1"))));
        }
        run.appendTail(out);
        return out.toString();
    }

    /** A tune of six rows in version 15 that has a run in every kind of
     *  column: a register, a sync length, and each column of a timer and of
     *  its mapping. Timer A starts in row 0, changes the prescaler and the
     *  count in row 2 and the mapping in row 3, has a deferred start in row
     *  4, and stops in row 5. The column of syncs has only 0 and 1, and so no
     *  runs. */
    private static final String RUNS = """
            {"format":"ymxs","version":15,"tunes":[{"title":"runs","composer":"",
            "writer":"TextTest","rate":50,"rows":6,"repeat":0,
            "sources":[{"name":"square","repeat":0,"values":[13,0]}],
            "transformations":[{"name":"half",
            "entries":[0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7]}],
            "registers":{"r7":[56,-4,62],"r8":[-5,12]},
            "syncs":{"a":[1,0,0,0,0,1]},"syncSteps":{"a":[-2,4,-3]},
            "timerA":{"source":[1,-3,1,-1],"target":[8,-5],"prescaler":[50,-1,100,-3],
            "count":[60,-1,61,-1,62,-1],"timerReset":[1,-3,1,-1],"placeReset":[1,-5],
            "deferred":[-4,1,-1],"mapping":{"r8":[1,-2,0,-2]},"first":[0,-5],
            "last":[1,-5],"stop":[-5,1]}}]}""";

    /** In the columns of the registers, the sync lengths, a timer and its
     *  mapping, a number -n is n cells of -1. Every run is written as one
     *  number. The tune is therefore written in the same way, whether its
     *  file had runs or cells (json.md 1.9). */
    @Test
    void aRunIsReadAndWrittenInEveryColumnOfRuns() {
        Multi read = Text.read(RUNS);
        assertEquals(Text.read(expanded(RUNS)), read, "the runs read as their cells");
        String text = Text.write(read);
        assertEquals(RUNS.replaceAll("\\s+", ""), text.replaceAll("\\s+", ""),
                "each run writes as one element");
        assertEquals(text, Text.write(Text.read(expanded(RUNS))), "the cells write as runs");
        assertEquals(text, Text.write(Text.read(text)), "and the text writes back as it reads");
        assertEquals(read, Text.read(RUNS.replace("[56,-4,62]", "[56,-2,-2,62]")
                .replace("[8,-5]", "[8,-1,-3,-1]")), "two runs side by side are one run");
        Tune tune = read.tunes().get(0);
        assertEquals(Map.of(Register.R7, 62, Register.R8, 12), Tunes.rows(tune).get(5)
                .registers(), "row 5 sets R7 and R8");
        assertEquals(Map.of(Voice.A, 4), Tunes.rows(tune).get(2).syncSteps());
        assertEquals(new Change(Optional.of(Prescaler.BY_100), OptionalInt.of(61), Map.of(),
                Optional.empty(), false, false), Tunes.rows(tune).get(2).operations()
                .get(Timer.A));
        assertEquals(new Change(Optional.empty(), OptionalInt.empty(),
                Map.of(Register.R8, Tunes.IDENTITY), Optional.empty(), false, false),
                Tunes.rows(tune).get(3).operations().get(Timer.A));
        assertTrue(start(tune, 4).deferred(), "row 4 defers its start");
        assertEquals(Optional.empty(), start(tune, 4).target());
        assertEquals(Tunes.STOP, Tunes.rows(tune).get(5).operations().get(Timer.A));
        assertEquals(Tunes.EMPTY, Tunes.rows(tune).get(1), "row 1 leaves every column");
    }

    /** A column with only runs is the same as a column that is not there, and
     *  is not written (json.md 1.9, 5.2, 5.5, 6.1). */
    @Test
    void aColumnOfRunsAloneIsAnAbsentColumn() {
        String alone = RUNS.replace("\"r8\":[-5,12]", "\"r8\":[-5,12],\"r9\":[-6]")
                .replace("\"syncSteps\":{\"a\":[-2,4,-3]}",
                        "\"syncSteps\":{\"a\":[-2,4,-3],\"b\":[-6]}")
                .replace("\"r8\":[1,-2,0,-2]}", "\"r8\":[1,-2,0,-2],\"r9\":[-6]}")
                .replace("}}]}", "},\"timerB\":{\"source\":[-6],\"stop\":[-6]}}]}");
        assertEquals(Text.read(RUNS), Text.read(alone));
        assertEquals(Text.write(Text.read(RUNS)), Text.write(Text.read(alone)));
    }

    /** A column has a cell for each row of the tune, after its runs are
     *  written out. The message for another length counts these cells, and
     *  that for a wrong element has the row of its cell (json.md 1.9, 8.1).
     */
    @Test
    void aRunPastTheLastRowIsTheLineOfItsLength() {
        assertEquals("r7 is 7 values long, and the tune has 6 rows",
                wrong(RUNS.replace("[56,-4,62]", "[56,-5,62]")));
        assertEquals("r8 is 5 values long, and the tune has 6 rows",
                wrong(RUNS.replace("[-5,12]", "[-4,12]")));
        assertEquals("r7 is 2147483649 values long, and the tune has 6 rows",
                wrong(RUNS.replace("[56,-4,62]", "[56,-2147483648]")));
        assertEquals("syncSteps a is 7 values long, and the tune has 6 rows",
                wrong(RUNS.replace("[-2,4,-3]", "[-2,4,-4]")));
        assertEquals("Timer A's count is 7 values long, and the tune has 6 rows",
                wrong(RUNS.replace("[60,-1,61,-1,62,-1]", "[60,-1,61,-1,62,-2]")));
        assertEquals("Timer A's stop is 7 values long, and the tune has 6 rows",
                wrong(RUNS.replace("[-5,1]", "[-6,1]")));
        assertEquals("Timer A's mapping r8 is 7 values long, and the tune has 6 rows",
                wrong(RUNS.replace("[1,-2,0,-2]", "[1,-2,0,-3]")));
        assertEquals("r7 at row 5 is \"x\", and this form requires a whole number",
                wrong(RUNS.replace("[56,-4,62]", "[56,-4,\"x\"]")));
        assertEquals("syncSteps a at row 3 is 2.5, and this form requires a whole number",
                wrong(RUNS.replace("[-2,4,-3]", "[-2,4,2.5,-2]")));
        assertEquals("Timer A's prescaler at row 5 is \"x\", and this form requires a whole"
                + " number", wrong(RUNS.replace("[50,-1,100,-3]", "[50,-1,100,-2,\"x\"]")));
        assertEquals("Timer A's mapping r8 at row 4 is 1.5, and this form requires a whole"
                + " number", wrong(RUNS.replace("[1,-2,0,-2]", "[1,-2,0,1.5,-1]")));
        assertEquals("r7 at row 1 is 3000000000, and this form requires a whole number",
                wrong(RUNS.replace("[56,-4,62]", "[56,3000000000,-3,62]")),
                "a number past 32 bits is one cell");
        assertEquals("r7 at row 5 is -3000000000, and this form requires a whole number",
                wrong(RUNS.replace("[56,-4,62]", "[56,-4,-3000000000]")));
    }

    /** A column of syncs has no runs, and neither has a file up to version
     *  12. A value below -1 is there read as any other wrong value (json.md
     *  1.9, 5.3, 5.4). */
    @Test
    void aRunIsOfAColumnOfRunsOfVersion13Alone() {
        assertEquals("syncs a at row 2 is -2, and a sync is 0 or 1",
                wrong(RUNS.replace("[1,0,0,0,0,1]", "[1,0,-2,0,0,1]")));
        assertEquals("syncs a is 3 values long, and the tune has 6 rows",
                wrong(RUNS.replace("[1,0,0,0,0,1]", "[1,-4,1]")));
        String twelve = TWELVE_STEPS.replace("[56,-1,-1,-1]", "[56,-2,-1,-1]");
        assertEquals("tune 1: row 1: R7 is 0 to 63, and this row sets it to -2", wrong(twelve),
                "-2 is a value of R7 in a file of version 12");
        assertEquals("r7 is 2 values long, and the tune has 4 rows",
                wrong(TWELVE_STEPS.replace("[56,-1,-1,-1]", "[56,-3]")));
    }

    /** A run counts as one element for the layout: a column continues on a
     *  new line after every 20 elements (json.md 9.6). */
    @Test
    void aRunIsOneElementOfALine() {
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < 33; at++) {
            rows.add(at % 3 == 0 ? Tunes.row(Map.of(Register.R0, at)) : Tunes.EMPTY);
        }
        String text = Text.write(Tunes.multi(Lists.tune("", "", "t", 50,
                Tunes.repeating(rows, 0))));
        assertTrue(text.contains("\"r0\": [0,-2,3,-2,6,-2,9,-2,12,-2,15,-2,18,-2,21,-2,24,-2,"
                + "27,-2,\n          30,-2]"), text);
        assertEquals(text, Text.write(Text.read(text)));
    }

    // ---------------------------------------------- a sync, SPEC.md 3.9

    /** A tune with syncs: of voice A in row 0, and of voices B and C in row
     *  2. Timer A has copy from frame on {@code syncToneA} from row 1 on, and
     *  that start sets the identity for R0 and R1, as a start in version 10
     *  does. */
    static Tune syncs() {
        Start start = Lists.copying(Tunes.target(25), Prescaler.BY_4, 100, true, true, false,
                Lists.identity(Tunes.target(25)), new Cut(0, 0));
        return Lists.tune("syncs", "", "TextTest", 50, Tunes.repeating(List.of(
                new Row(Map.of(Register.R0, 100, Register.R1, 1, Register.R7, 56), Map.of(),
                        Set.of(Voice.A), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, start), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(Register.R2, 50), Map.of(), Set.of(Voice.B, Voice.C), Map.of(), Set.of(), Set.of())), 0));
    }

    /** {@code syncs} has a column of 0 and 1 for each voice that some row
     *  syncs, and the targets {@code syncToneA} to {@code syncToneC} are 25
     *  to 27. Both are an error of a file before version 10 (json.md 2.4,
     *  5.4, 6.6). */
    @Test
    void aSyncCrossesTheForm() {
        String text = Text.write(Tunes.multi(syncs()));
        assertTrue(text.contains("\"syncs\": {"), text);
        assertTrue(text.contains("\"a\": [1,0,0],"), text);
        assertTrue(text.contains("\"c\": [0,0,1]"), text);
        assertTrue(text.contains("\"target\": [-1,25,-1],"), text);
        assertEquals(Tunes.multi(syncs()), Text.read(text), "the text reads back");
        String nine = expanded(text).replace("\"version\": " + Json.ONE_COLUMN,
                "\"version\": 9");
        assertEquals("syncs, and version 9 has no syncs", String.valueOf(assertThrows(
                IllegalArgumentException.class, () -> Text.read(nine)).getMessage()));
        String targets = """
                {"format":"ymxs","version":9,"tunes":[{"title":"t","composer":"",
                "writer":"TextTest","rate":50,"rows":1,"repeat":0,"sources":[],
                "transformations":[],"registers":{},
                "timerA":{"shape":[0],"target":[25],"source":[0],"prescaler":[4],
                "count":[100],"timerReset":[1],"placeReset":[1],"deferred":[0],
                "mapping":[0],"first":[0],"last":[0]}}]}""";
        assertEquals(Tunes.multi(Lists.tune("t", "", "TextTest", 50, Tunes.repeating(List.of(syncs().table().rows().get(1)), 0))),
                Text.read(targets.replace("\"version\":9", "\"version\":10")),
                "a target of 25 in a file of version 10");
        assertEquals("target 25, and version 9 reaches 0 to 24", String.valueOf(assertThrows(
                IllegalArgumentException.class, () -> Text.read(targets)).getMessage()));
        String two = text.replace("\"a\": [1,0,0],", "\"a\": [2,0,0],");
        assertEquals("syncs a at row 0 is 2, and a sync is 0 or 1", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Text.read(two))
                        .getMessage()));
    }

    /** {@link #syncs} with sync lengths. Row 1, which starts copy from frame
     *  on syncToneA, sets 2 for voice A, which the voice keeps. Row 2 sets 3
     *  for voice B and 8 for voice C, and syncs both. */
    static Tune syncSteps() {
        List<Row> rows = syncs().table().rows();
        return Lists.tune("sync lengths", "", "TextTest", 50, Tunes.repeating(List.of(
                rows.get(0),
                new Row(rows.get(1).registers(), rows.get(1).operations(), Set.of(),
                        Map.of(Voice.A, 2), Set.of(), Set.of()),
                new Row(rows.get(2).registers(), Map.of(), Set.of(Voice.B, Voice.C),
                        Map.of(Voice.B, 3, Voice.C, 8), Set.of(), Set.of())), 0));
    }

    /** {@code syncSteps} has a column for each voice whose length some row
     *  sets, with -1 where a row leaves it as it is. A row can also set 1.
     *  The object is an error of a file before version 12, and a length
     *  outside 1 to 16 is an error of the structure (json.md 2.4, 5.5). */
    @Test
    void aSyncLengthCrossesTheForm() {
        String text = Text.write(Tunes.multi(syncSteps()));
        assertTrue(text.contains("\"syncSteps\": {"), text);
        assertTrue(text.contains("\"a\": [-1,2,-1],"), text);
        assertTrue(text.contains("\"c\": [-2,8]"), text);
        assertTrue(text.indexOf("\"syncs\": {") < text.indexOf("\"syncSteps\": {"), text);
        assertEquals(Tunes.multi(syncSteps()), Text.read(text), "the text reads back");
        assertFalse(Text.write(Tunes.multi(syncs())).contains("syncSteps"),
                "a tune whose rows set no sync length has no syncSteps");
        List<Row> rows = syncs().table().rows();
        Tune ones = Lists.tune("syncs", "", "TextTest", 50, Tunes.repeating(List.of(rows.get(0),
                new Row(rows.get(1).registers(), rows.get(1).operations(), Set.of(),
                        Map.of(Voice.A, 1), Set.of(), Set.of()), rows.get(2)), 0));
        String one = Text.write(Tunes.multi(ones));
        assertTrue(one.contains("\"a\": [-1,1,-1]"), one);
        assertEquals(Tunes.multi(ones), Text.read(one),
                "a row that sets a sync length of 1 reads back as one that sets it");
        String eleven = expanded(text).replace("\"version\": " + Json.ONE_COLUMN,
                "\"version\": 11");
        assertEquals("syncSteps, and version 11 has no sync lengths", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Text.read(eleven))
                        .getMessage()));
        String half = text.replace("\"a\": [-1,2,-1],", "\"a\": [-1,2.5,-1],");
        assertEquals("syncSteps a at row 1 is 2.5, and this form requires a whole number",
                String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Text.read(half)).getMessage()));
        String outside = text.replace("\"a\": [-1,2,-1],", "\"a\": [0,17,-1],");
        assertEquals("tune 1: row 0: a sync length of 0 for voice A: a sync is 1 to 16 steps\n"
                + "tune 1: row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps",
                String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Text.read(outside)).getMessage()));
        String flat = text.replace("\"syncSteps\": {", "\"syncSteps\": 1, \"x\": {");
        assertEquals("syncSteps is 1, and this form requires a column a voice",
                String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Text.read(flat)).getMessage()));
    }

    /** A tune of version 12 with four rows, which repeats to row 1. The sync
     *  lengths of voice A are 2, 2, 2 and 3, and those of voice C 1, 1, 1 and
     *  5 (json.md 5.5). */
    static final String TWELVE_STEPS = """
            {"format":"ymxs","version":12,"tunes":[{"title":"t","composer":"",
            "writer":"TextTest","rate":50,"rows":4,"repeat":1,"sources":[],
            "transformations":[],"registers":{"r7":[56,-1,-1,-1]},
            "syncSteps":{"a":[2,2,2,3],"c":[1,1,1,5]}}]}""";

    /** The tune of {@link #TWELVE_STEPS}. A row sets a length where it
     *  differs from the row before, and before row 0 the length is 1. The
     *  repeat row also sets one that differs from the last row, which is the
     *  1 of voice C. */
    static Tune twelveSteps() {
        return new Tune(new Metadata("t", "", "TextTest"), 50, List.of(), List.of(),
                Tunes.repeating(List.of(
                new Row(Map.of(Register.R7, 56), Map.of(), Set.of(), Map.of(Voice.A, 2), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(), Set.of(), Map.of(Voice.A, 2, Voice.C, 1), Set.of(), Set.of()),
                Tunes.EMPTY,
                new Row(Map.of(), Map.of(), Set.of(), Map.of(Voice.A, 3, Voice.C, 5), Set.of(), Set.of())), 1));
    }

    /** A file of version 12 has the length of every voice in every row. The
     *  tune has only the lengths that change, so that each row has the same
     *  length as in the file, also when the tune repeats (json.md 5.5). */
    @Test
    void aSyncLengthOfVersionTwelveReadsAsTheLengthsTheRowsSet() {
        assertEquals(Tunes.multi(twelveSteps()), Text.read(TWELVE_STEPS));
        String text = Text.write(Text.read(TWELVE_STEPS));
        assertTrue(text.contains("\"a\": [2,2,-1,3],"), text);
        assertTrue(text.contains("\"c\": [-1,1,-1,5]"), text);
        assertEquals("tune 1: row 0: a sync length of 17 for voice A: a sync is 1 to 16 steps\n"
                + "tune 1: row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps",
                wrong(TWELVE_STEPS.replace("[2,2,2,3]", "[17,17,17,3]")),
                "a length outside 1 to 16 is the line of each row that sets it, row 0 and"
                        + " the repeat row");
    }

    /** A file of version 11 has {@code evenSyncs}, with a column of 0 and 1
     *  for each voice. A 1 is a sync length of 2 in that row. In another
     *  version the object is an error of the form (json.md 2.4, 5.5). */
    @Test
    void anEvenSyncOfVersionElevenReadsAsTwoSteps() {
        String eleven = """
                {"format": "ymxs","version": 11,"tunes":[{"title":"syncs","composer":"",
                "writer":"TextTest","rate":50,"rows":3,"repeat":0,"sources":[],
                "transformations":[],"registers":{"r0":[100,-1,-1],"r1":[1,-1,-1],
                "r2":[-1,-1,50],"r7":[56,-1,-1]},"evenSyncs": {"a": [0,1,0]},
                "syncs":{"a":[1,0,0],"b":[0,0,1],"c":[0,0,1]},
                "timerA":{"shape":[-1,0,-1],"target":[-1,25,-1],"source":[-1,0,-1],
                "prescaler":[-1,4,-1],"count":[-1,100,-1],"timerReset":[-1,1,-1],
                "placeReset":[-1,1,-1],"deferred":[-1,0,-1],"mapping":[-1,0,-1],
                "first":[-1,0,-1],"last":[-1,0,-1]}}]}""";
        List<Row> rows = syncs().table().rows();
        Tune two = Lists.tune("syncs", "", "TextTest", 50, Tunes.repeating(List.of(rows.get(0),
                new Row(rows.get(1).registers(), rows.get(1).operations(), Set.of(),
                        Map.of(Voice.A, 2), Set.of(), Set.of()),
                new Row(rows.get(2).registers(), rows.get(2).operations(), rows.get(2).syncs(),
                        Map.of(Voice.A, 1), Set.of(), Set.of())), 0));
        assertEquals(Tunes.multi(two), Text.read(eleven),
                "an even sync is 2 steps, and the row after it sets 1");
        String twelve = eleven.replace("\"version\": 11", "\"version\": " + Json.VERSION);
        assertEquals("evenSyncs, and version " + Json.VERSION + " has no even syncs",
                String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Text.read(twelve)).getMessage()));
        String ten = eleven.replace("\"version\": 11", "\"version\": 10");
        assertEquals("evenSyncs, and version 10 has no even syncs", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Text.read(ten)).getMessage()));
        String two2 = eleven.replace("\"a\": [0,1,0]}", "\"a\": [0,2,0]}");
        assertEquals("evenSyncs a at row 1 is 2, and an even sync is 0 or 1", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Text.read(two2))
                        .getMessage()));
    }

    /** A tune with a source of three values a row on {@code syncVoiceA}. Row
     *  0 starts it on Timer A with {@code timerReset} set and a sync length
     *  of 4, so that the start itself syncs voice A (SPEC.md 3.9.5, 4.3). Row
     *  1 changes the count, and row 2 sets the length to 1 and stops the
     *  timer. */
    static Tune syncVoice() {
        Source notes = new Source("notes", Tunes.repeating(List.of(List.of(100, 1, 15),
                List.of(90, 1, 12)), 0));
        return Lists.tune("sync voice", "", "TextTest", 50, Tunes.repeating(List.of(
                new Row(Map.of(Register.R7, 62), Map.of(Timer.A, Lists.start(Tunes.target(28),
                        notes, Tunes.retune(Prescaler.BY_4, 100, true, true), false,
                        Map.of())), Set.of(), Map.of(Voice.A, 4), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.bend(Prescaler.BY_4, 90)), Set.of(),
                        Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(Voice.A, 1), Set.of(), Set.of())),
                0));
    }

    /** The targets {@code syncVoiceA} to {@code syncVoiceC} are 28 to 30.
     *  Before version 13 the highest target is 27 (json.md 2.4, 6.6). */
    @Test
    void aSyncVoiceTargetCrossesTheForm() {
        String text = Text.write(Tunes.multi(syncVoice()));
        assertTrue(text.contains("\"target\": [28,-2],"), text);
        assertTrue(text.contains("\"a\": [4,-1,1]"), text);
        assertEquals(Tunes.multi(syncVoice()), Text.read(text), "the text reads back");
        assertEquals(List.of(), Check.writing(syncVoice()));
        String twelve = """
                {"format":"ymxs","version":12,"tunes":[{"title":"t","composer":"",
                "writer":"TextTest","rate":50,"rows":1,"repeat":0,"sources":[],
                "transformations":[],"registers":{},
                "timerA":{"shape":[0],"target":[28],"source":[0],"prescaler":[4],
                "count":[100],"timerReset":[1],"placeReset":[1],"deferred":[0],
                "mapping":[0],"first":[0],"last":[0]}}]}""";
        for (int version : List.of(10, 11, 12)) {
            for (int target : List.of(28, 30)) {
                assertEquals("target " + target + ", and version " + version
                        + " reaches 0 to 27", wrong(twelve.replace("\"version\":12",
                                "\"version\":" + version).replace("[28]", "[" + target + "]")));
            }
        }
        Tune tone = Tunes.tune(Text.read(twelve.replace("[28]", "[27]")), 1);
        assertEquals(Optional.of(Tunes.target(27)), Tunes.rows(tone).get(0).operations()
                .get(Timer.A) instanceof Start start ? start.target() : Optional.empty(),
                "a target of 27 in a file of version 12");
    }

    /** {@code syncToneA} needs two values a row, as {@code setToneA} does. A
     *  source with one value a row is an error. */
    @Test
    void aSyncTargetReadsTwoValuesARow() {
        String one = """
                {"format":"ymxs","version":10,"tunes":[{"title":"","composer":"",
                "writer":"t","rate":50,"rows":1,"repeat":0,
                "sources":[{"name":"one","repeat":0,"values":[12]}],
                "transformations":[],"registers":{"r7":[56]},
                "timerA":{"shape":[0],"target":[25],"source":[1],
                "prescaler":[50],"count":[60],"timerReset":[1],"placeReset":[1],
                "deferred":[0],"mapping":[0],"first":[0],"last":[0]}}]}""";
        assertEquals("a source of 1 values a row on syncToneA, which reads 2", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Text.read(one))
                        .getMessage()));
    }

    // --------------------- claims and restores, versions 14 and 15

    /** {@link #THIRTEEN} in version 14, with claims and restores. Row 0
     *  claims Timer A and row 2 restores it. Row 1 claims and restores Timer
     *  D, which has no operations. */
    private static final String FOURTEEN = """
            {"format":"ymxs","version":14,"tunes":[{"title":"","composer":"",
            "writer":"t","rate":50,"rows":3,"repeat":0,
            "sources":[{"name":"square","repeat":0,"values":[13,0]}],
            "transformations":[],"registers":{"r7":[56,-1,-1]},
            "timerA":{"source":[1,-1,-1],"target":[8,-1,-1],"prescaler":[50,-1,-1],
            "count":[60,61,-1],"timerReset":[1,-1,-1],"placeReset":[1,-1,-1],
            "stop":[-1,-1,1],"claim":[1,-1,-1],"restore":[-1,-1,1]},
            "timerD":{"claim":[-1,1,-1],"restore":[-1,1,-1]}}]}""";

    /** The same tune in version 15, where each timer has one column for
     *  claims and restores. */
    private static final String FIFTEEN = FOURTEEN
            .replace("\"version\":14", "\"version\":15")
            .replace("\"claim\":[1,-1,-1],\"restore\":[-1,-1,1]",
                    "\"claimRestore\":[1,-1,2]")
            .replace("\"claim\":[-1,1,-1],\"restore\":[-1,1,-1]",
                    "\"claimRestore\":[-1,3,-1]");

    /** The tune of {@link #FOURTEEN} and {@link #FIFTEEN}. */
    static Tune claims() {
        Tune tune = thirteen(new Change(Optional.empty(), OptionalInt.of(61), Map.of(),
                Optional.empty(), false, false));
        List<Row> rows = tune.table().rows();
        return Lists.withRows(tune, List.of(
                claiming(rows.get(0), Set.of(Timer.A), Set.of()),
                claiming(rows.get(1), Set.of(Timer.D), Set.of(Timer.D)),
                claiming(rows.get(2), Set.of(), Set.of(Timer.A))));
    }

    /** {@code row} with these claims and restores. */
    static Row claiming(Row row, Set<Timer> claims, Set<Timer> restores) {
        return new Row(row.registers(), row.operations(), row.syncs(), row.syncSteps(),
                claims, restores);
    }

    /** {@code claimRestore} is 1 where a row claims the timer, 2 where it
     *  restores it, and 3 for both. It comes after {@code stop}, and is
     *  written only where some row has one. Such a timer is in the file also
     *  without operations (json.md 6.1, 6.3). */
    @Test
    void aClaimAndARestoreCrossTheForm() {
        assertEquals(Tunes.multi(claims()), Text.read(FIFTEEN));
        assertEquals(FIFTEEN.replaceAll("\\s+", "").replace(",-1,-1]", ",-2]")
                .replace("[-1,-1,1]", "[-2,1]"),
                Text.write(Tunes.multi(claims())).replaceAll("\\s+", ""));
        assertEquals(List.of(), Check.of(claims()));
        assertEquals(Set.of(Timer.A, Timer.D), Tunes.explicit(claims()));
        assertFalse(Text.write(Text.read(THIRTEEN)).contains("claim"),
                "a tune whose rows claim no timer has no claimRestore column");
        Row stop = Tunes.rows(Tunes.tune(Text.read(FIFTEEN.replace("[1,-1,2]", "[1,2,3]")),
                1)).get(2);
        assertEquals(Set.of(Timer.A), stop.claims());
        assertEquals(Set.of(Timer.A), stop.restores());
        assertEquals(Tunes.STOP, stop.operations().get(Timer.A),
                "a row that claims a timer, stops it and restores it");
    }

    /** A file of version 14 has two columns, {@code claim} and
     *  {@code restore}, with a 1 where a row does so. It reads as the same
     *  tune as in version 15 (json.md 2.4, 6.1). */
    @Test
    void aFileOfVersion14HasTheClaimsAndTheRestoresInTwoColumns() {
        assertEquals(Text.read(FIFTEEN), Text.read(FOURTEEN));
        assertEquals(Text.write(Text.read(FIFTEEN)), Text.write(Text.read(FOURTEEN)));
        assertEquals(Text.read(FIFTEEN.replace("[1,-1,2]", "[1,2,3]")),
                Text.read(FOURTEEN.replace("\"claim\":[1,-1,-1]", "\"claim\":[1,-1,1]")
                        .replace("\"restore\":[-1,-1,1]", "\"restore\":[-1,1,1]")));
        assertEquals("timerA claim at row 0 is 2, and claim is 1 or -1", wrong(FOURTEEN
                .replace("\"claim\":[1,-1,-1]", "\"claim\":[2,-1,-1]")));
        assertEquals("timerD restore at row 1 is 0, and restore is 1 or -1", wrong(FOURTEEN
                .replace("\"restore\":[-1,1,-1]", "\"restore\":[-1,0,-1]")));
        assertEquals("tune 1: row 1: Timer D: a claim of a timer the tune has already",
                wrong(FOURTEEN.replace("\"timerD\":{\"claim\":[-1,1,-1]",
                        "\"timerD\":{\"claim\":[1,1,-1]")),
                "an error of the structure");
    }

    /** A column of another version is an error of the form. The columns are
     *  checked in the order {@code claim}, {@code restore},
     *  {@code claimRestore} (json.md 2.4, 7.1, 8.1). */
    @Test
    void aClaimColumnOfAnotherVersionIsAnError() {
        String thirteen = FOURTEEN.replace("\"version\":14", "\"version\":13");
        String restore = thirteen.replace(",\"claim\":[1,-1,-1]", "");
        assertEquals("timerA claim, and version 13 has no claims", wrong(thirteen));
        assertEquals("timerA restore, and version 13 has no restores", wrong(restore));
        assertEquals("timerD claim, and version 13 has no claims", wrong(restore
                .replace(",\"restore\":[-1,-1,1]", "")));
        String both = "\"claimRestore\":[1,-1,2],\"restore\":[-1,-1,1]";
        for (int version : List.of(13, 12, 3)) {
            String before = "\"version\":" + version;
            assertEquals("timerA claimRestore, and version " + version + " has no claims",
                    wrong(FIFTEEN.replace("\"version\":15", before)));
            assertEquals("timerA restore, and version " + version + " has no restores",
                    wrong(FIFTEEN.replace("\"version\":15", before)
                            .replace("\"claimRestore\":[1,-1,2]", both)));
        }
        assertEquals("timerA claimRestore, and version 14 has claim and restore",
                wrong(FIFTEEN.replace("\"version\":15", "\"version\":14")));
        assertEquals("timerA claimRestore, and version 14 has claim and restore",
                wrong(FOURTEEN.replace("\"restore\":[-1,-1,1]", both)));
        assertEquals("timerA claim, and version 15 has claimRestore",
                wrong(FOURTEEN.replace("\"version\":14", "\"version\":15")));
        assertEquals("timerA restore, and version 15 has claimRestore",
                wrong(FIFTEEN.replace("\"claimRestore\":[1,-1,2]", both)));
        assertEquals("timerA claim, and version 16 has claimRestore",
                wrong(FOURTEEN.replace("\"version\":14", "\"version\":16")));
    }

    /** A cell of {@code claimRestore} is 1, 2, 3 or -1, and is checked after
     *  the {@code stop} of its row. The column can have runs (json.md 1.9,
     *  6.4, 8.1). */
    @Test
    void aCellOfClaimRestoreIsOneToThree() {
        for (int cell : List.of(0, 4, 5)) {
            assertEquals("timerA claimRestore at row 2 is " + cell + ", and claimRestore is"
                    + " 1, 2, 3 or -1", wrong(FIFTEEN.replace("[1,-1,2]", "[1,-1," + cell
                    + "]")));
        }
        assertEquals("Timer A's claimRestore at row 2 is \"2\", and this form requires a whole"
                + " number", wrong(FIFTEEN.replace("[1,-1,2]", "[1,-1,\"2\"]")));
        assertEquals("Timer A's claimRestore is 4 values long, and the tune has 3 rows",
                wrong(FIFTEEN.replace("[1,-1,2]", "[1,-2,2]")), "a run of two cells");
        assertEquals("Timer A's claimRestore is 1, and this form requires a column",
                wrong(FIFTEEN.replace("[1,-1,2]", "1")));
        assertEquals("timerA stop at row 2 is 2, and stop is 1 or -1", wrong(FIFTEEN
                .replace("\"stop\":[-1,-1,1]", "\"stop\":[-1,-1,2]")
                .replace("[1,-1,2]", "[1,-1,4]")), "the stop of the row, then its claim");
        assertEquals("tune 1: row 1: Timer D: a claim of a timer the tune has already",
                wrong(FIFTEEN.replace("[-1,3,-1]", "[1,3,-1]")),
                "an error of the structure");
    }

    /** {@code author} and {@code comments} are optional in every version, and
     *  empty where the file does not have them. A value that is not a text is
     *  an error of the form (json.md 3.1, 3.2, 8.1). */
    @Test
    void anAuthorAndCommentsAreOptionalTexts() {
        Tune tune = Text.read(SEVEN.replace("\"composer\":\"\"",
                "\"author\":\"Steen\",\"composer\":\"\",\"comments\":\"one\\ntwo\""))
                .tunes().get(0);
        assertEquals("Steen", tune.metadata().author(), "version 7 reads the author");
        assertEquals("one\ntwo", tune.metadata().comments(), "version 7 reads the comments");
        Tune plain = Text.read(SEVEN).tunes().get(0);
        assertEquals("", plain.metadata().author() + plain.metadata().comments(),
                "a file without them");
        assertEquals("author is 3, and this form requires a text", wrong(SEVEN.replace(
                "\"composer\":\"\"", "\"author\":3,\"composer\":\"\"")));
        assertEquals("comments is null, and this form requires a text", wrong(SEVEN.replace(
                "\"composer\":\"\"", "\"composer\":\"\",\"comments\":null")));
    }

    // -------------------- scales, detunes and pitch targets, version 16

    /** A tune of eight rows with both scales, three detunes and an effect on
     *  each pitch target. Its starts set a note, a detune, both or neither. A
     *  run of empty cells is as long as it can be, as a writer has it. */
    private static final String SIXTEEN = """
            {"format":"ymxs","version":16,"tunes":[{"title":"pitches","composer":"",
            "writer":"t","rate":50,"rows":8,"repeat":0,
            "sources":[{"name":"triangle","repeat":0,"values":[0,1,2,1]},
            {"name":"buzzer","repeat":0,"values":[[0,8],[1,8],[2,8]]}],
            "transformations":[],
            "toneScale":{"period":268369920,"octave":512},
            "buzzerScale":{"period":2147483647,"octave":16384},
            "detunes":[{"name":"flat","entries":[0,0,0]},
            {"name":"down, up","entries":[-12,0,12]},
            {"name":"","entries":[-16383,-1,0]}],
            "registers":{"r7":[56,-7]},
            "timerA":{"source":[1,-7],"target":[31,-7],"prescaler":[4,-7],
            "count":[100,-2,90,-4],"timerReset":[1,-7],"placeReset":[1,-3,1,-3],
            "first":[-5,1,-2],"last":[-5,3,-2],"note":[700,-2,712,-1,16383,-2],
            "detune":[1,-3,2,3,-2],"stop":[-7,1]},
            "timerB":{"source":[-1,1,-2,1,1,1,-1],"target":[-1,32,-6],
            "prescaler":[-1,10,-6],"count":[-1,0,-6],"placeReset":[-2,1,-5],
            "note":[-1,0,-2,24,-3],"detune":[-1,1,-3,2,-2]},
            "timerC":{"source":[-2,1,-5],"target":[-2,33,-5],
            "prescaler":[-2,200,-5],"count":[255,-7],"timerReset":[-4,1,-3],
            "placeReset":[-4,1,-3],"first":[-4,1,-3],"last":[-4,3,-3],
            "note":[900,-3,901,-3],"detune":[-2,2,-5]},
            "timerD":{"source":[2,-7],"target":[34,-7],"prescaler":[50,-7],
            "count":[60,-2,61,-4],"timerReset":[1,-7],"placeReset":[1,-7],
            "note":[5000,-2,5100,-4],"detune":[2,-7],"stop":[-7,1]}}]}""";

    /** The tune of {@link #SIXTEEN}. */
    static Tune pitches() {
        Cut late = new Cut(1, 3);
        Source triangle = Tunes.repeating("triangle", List.of(0, 1, 2, 1), 0);
        Source buzzer = new Source("buzzer", Tunes.repeating(List.of(List.of(0, 8),
                List.of(1, 8), List.of(2, 8)), 0));
        return new Tune(new Metadata("pitches", "", "t"), 50, List.of(triangle, buzzer), List.of(),
                Tunes.repeating(List.of(
                        acting(Map.of(Register.R7, 56), Map.of(
                                Timer.A, starts(1, 31, change(Prescaler.BY_4, 100, null, 700,
                                        1, true, true)),
                                Timer.C, change(null, 255, null, 900, -1, false, false),
                                Timer.D, starts(2, 34, change(Prescaler.BY_50, 60, null, 5000,
                                        2, true, true)))),
                        acting(Map.of(), Map.of(Timer.B, starts(1, 32, change(Prescaler.BY_10,
                                0, null, 0, 1, false, false)))),
                        acting(Map.of(), Map.of(
                                Timer.B, change(null, -1, null, -1, -1, false, true),
                                Timer.C, starts(1, 33, change(Prescaler.BY_200, -1, null, -1,
                                        2, false, false)))),
                        acting(Map.of(), Map.of(
                                Timer.A, change(null, 90, null, 712, -1, false, false),
                                Timer.D, change(null, 61, null, 5100, -1, false, false))),
                        acting(Map.of(), Map.of(
                                Timer.A, change(null, -1, null, -1, 2, false, true),
                                Timer.B, starts(1, -1, change(null, -1, null, 24, -1, false,
                                        false)),
                                Timer.C, change(null, -1, late, 901, -1, true, true))),
                        acting(Map.of(), Map.of(
                                Timer.A, change(null, -1, late, 16_383, 3, false, false),
                                Timer.B, starts(1, -1, change(null, -1, null, -1, 2, false,
                                        false)))),
                        acting(Map.of(), Map.of(Timer.B, starts(1, -1, change(null, -1, null,
                                -1, -1, false, false)))),
                        acting(Map.of(), Map.of(Timer.A, Tunes.STOP, Timer.D, Tunes.STOP))),
                        0),
                Optional.of(new Scale(268_369_920, 512)),
                Optional.of(new Scale(2_147_483_647, 16_384)),
                List.of(new Detune("flat", List.of(0, 0, 0)),
                        new Detune("down, up", List.of(-12, 0, 12)),
                        new Detune("", List.of(-16_383, -1, 0))));
    }

    private static Row acting(Map<Register, Integer> registers,
                              Map<Timer, Operation> operations) {
        return new Row(registers, operations, Set.of(), Map.of(), Set.of(), Set.of());
    }

    /** A start of source {@code source}, on the target with that number or,
     *  for -1, on the one that the timer keeps. */
    private static Start starts(int source, int target, Change change) {
        return new Start(source, target < 0 ? Optional.empty()
                : Optional.of(Tunes.target(target)), false, change);
    }

    /** A change without a mapping. A null or -1 leaves the field out. */
    private static Change change(@Nullable Prescaler prescaler, int count, @Nullable Cut cut,
            int note, int detune, boolean timerReset, boolean placeReset) {
        return new Change(Optional.ofNullable(prescaler), value(count), Map.of(),
                Optional.ofNullable(cut), value(note), value(detune), timerReset, placeReset);
    }

    private static OptionalInt value(int cell) {
        return cell < 0 ? OptionalInt.empty() : OptionalInt.of(cell);
    }

    /** The scales and the detunes come after the transformations, and
     *  {@code note} and {@code detune} between {@code last} and {@code stop}.
     *  A negative entry of a detune is one entry and no run (json.md 1.9, 3.9,
     *  3.10, 6.1, 9.2). */
    @Test
    void scalesDetunesAndPitchTargetsCrossTheForm() {
        assertEquals(Tunes.multi(pitches()), Text.read(SIXTEEN));
        String text = Text.write(Tunes.multi(pitches()));
        assertEquals(SIXTEEN.replaceAll("\\s+", ""), text.replaceAll("\\s+", ""));
        assertEquals(text, Text.write(Text.read(text)));
        assertTrue(text.contains("""
                      "transformations": [],
                      "toneScale": {
                        "period": 268369920,
                        "octave": 512
                      },
                      "buzzerScale": {
                        "period": 2147483647,
                        "octave": 16384
                      },
                      "detunes": [
                        {"name": "flat", "entries": [0,0,0]},
                        {"name": "down, up", "entries": [-12,0,12]},
                        {"name": "", "entries": [-16383,-1,0]}
                      ],
                      "registers": {
                """), text);
    }

    /** A row can set the note alone, the detune alone or both, without another
     *  field. That is a change, and not a row without an operation (json.md
     *  6.2). This reads the tune without the check of the structure. */
    @Test
    void aNoteOrADetuneAloneIsAChange() throws IOException {
        List<Row> rows = Tunes.rows(Json.tune(new ObjectMapper().readTree("""
                {"title":"","composer":"","writer":"t","rate":50,"rows":4,"repeat":0,
                "sources":[],"transformations":[],
                "timerA":{"note":[700,-1,712,-1],"detune":[-1,2,3,-1]}}""")));
        assertEquals(Map.of(Timer.A, change(null, -1, null, 700, -1, false, false)),
                rows.get(0).operations());
        assertEquals(Map.of(Timer.A, change(null, -1, null, -1, 2, false, false)),
                rows.get(1).operations());
        assertEquals(Map.of(Timer.A, change(null, -1, null, 712, 3, false, false)),
                rows.get(2).operations());
        assertEquals(Map.of(), rows.get(3).operations());
    }

    /** A multi is of version 16 where a tune has a scale, a detune, a note or
     *  a pitch target, and otherwise of version 15 (json.md 2.1). A file of
     *  version 16 without these reads as the same file of version 15. */
    @Test
    void onlyAMultiWithPitchesIsOfVersion16() {
        Tune plain = claims();
        assertEquals(Json.ONE_COLUMN, Json.version(Tunes.multi(plain)));
        assertTrue(Text.write(Tunes.multi(plain)).contains("\"version\": 15,"));
        assertEquals(Text.write(Text.read(FIFTEEN)), Text.write(Text.read(FIFTEEN.replace(
                "\"version\":15", "\"version\":16"))));
        Optional<Scale> scale = Optional.of(new Scale(65_536, 128));
        for (Tune one : List.of(
                scaled(plain, scale, Optional.empty(), List.of()),
                scaled(plain, Optional.empty(), scale, List.of()),
                scaled(plain, Optional.empty(), Optional.empty(),
                        List.of(new Detune("", List.of(0)))),
                Lists.withRows(plain, List.of(acting(Map.of(), Map.of(Timer.D,
                        change(null, -1, null, 0, -1, false, false))))),
                Lists.withRows(plain, List.of(acting(Map.of(), Map.of(Timer.D,
                        change(null, -1, null, -1, 1, false, false))))),
                Lists.withRows(plain, List.of(acting(Map.of(), Map.of(Timer.D,
                        starts(1, 34, change(null, -1, null, -1, -1, false, false)))))))) {
            Multi multi = new Multi(List.of(plain, one));
            assertEquals(Json.PITCHES, Json.version(multi), one.toString());
            assertTrue(Text.write(multi).contains("\"version\": 16,"), one.toString());
        }
    }

    private static Tune scaled(Tune tune, Optional<Scale> toneScale,
                               Optional<Scale> buzzerScale, List<Detune> detunes) {
        return new Tune(tune.metadata(), tune.rate(), tune.sources(),
                tune.transformations(), tune.table(), toneScale, buzzerScale, detunes);
    }

    /** A file before version 16 has no pitches. The keys of the scales and
     *  the detunes are skipped there, as each unknown key is. A column
     *  {@code note} or {@code detune} is an error of the form, after the
     *  columns for claims, and so is a target above 30 (json.md 2.2, 2.4,
     *  7.1, 8.1). */
    @Test
    void aFileBeforeVersion16HasNoPitches() {
        String keys = "\"toneScale\":7,\"buzzerScale\":null,\"detunes\":{},\"registers\"";
        assertEquals(Text.read(SEVEN), Text.read(SEVEN.replace("\"registers\"", keys)));
        for (int version : List.of(13, 14, 15)) {
            String text = THIRTEEN.replace("\"version\":13", "\"version\":" + version);
            assertEquals(Text.read(THIRTEEN), Text.read(text.replace("\"registers\"", keys)));
            for (String column : List.of("note", "detune")) {
                assertEquals("timerA " + column + ", and version " + version + " has no "
                        + column + "s", wrong(text.replace("\"stop\"", "\"" + column
                        + "\":[-3],\"stop\"")));
            }
            for (int target : List.of(31, 34, 35)) {
                assertEquals("target " + target + ", and version " + version
                        + " reaches 0 to 30", wrong(text.replace("[8,-1,-1]",
                                "[" + target + ",-1,-1]")));
            }
        }
        assertEquals("timerA note, and version 7 has no notes", wrong(SEVEN.replace(
                "\"deferred\"", "\"detune\":[1,1],\"note\":[1,1],\"deferred\"")),
                "the note, then the detune");
        assertEquals("timerA claim, and version 13 has no claims", wrong(FOURTEEN.replace(
                "\"version\":14", "\"version\":13").replace("\"stop\"",
                        "\"note\":[-3],\"stop\"")));
        assertEquals("no target 35: a tune reaches 0 to 34", wrong(SIXTEEN.replace(
                "[31,-7]", "[35,-7]")));
    }

    /** Each error of the form in a scale, a detune, or a column of a note or a
     *  detune, in the order in which they are read: the tone scale, the buzzer
     *  scale, the detunes and then the registers (json.md 7.1, 8.1, 8.2). */
    @Test
    void eachErrorOfAScaleOrADetuneIsItsLine() {
        String tone = "{\"period\":268369920,\"octave\":512}";
        String buzzer = "{\"period\":2147483647,\"octave\":16384}";
        String pair = ", and this form requires a period and an octave";
        String whole = ", and this form requires a whole number";
        assertEquals("toneScale is null" + pair, wrong(SIXTEEN.replace(tone, "null")));
        assertEquals("toneScale is an array" + pair, wrong(SIXTEEN.replace(tone, "[1,128]")
                .replace(buzzer, "2")), "the tone scale, then the buzzer scale");
        assertEquals("buzzerScale is \"2\"" + pair, wrong(SIXTEEN.replace(buzzer, "\"2\"")
                .replace("\"detunes\":[", "\"detunes\":2,\"x\":[")),
                "the scales, then the detunes");
        assertEquals("period is null" + whole, wrong(SIXTEEN.replace(tone, "{}")));
        assertEquals("period is 1.5" + whole, wrong(SIXTEEN.replace(buzzer,
                "{\"octave\":\"x\",\"period\":1.5}")), "the period, then the octave");
        assertEquals("octave is null" + whole, wrong(SIXTEEN.replace(",\"octave\":512", "")));
        assertEquals("octave is \"x\"" + whole, wrong(SIXTEEN.replace("16384", "\"x\"")));
        String array = ", and this form requires an array";
        assertEquals("detunes is null" + array, wrong(SIXTEEN.replace("\"detunes\":[",
                "\"detunes\":null,\"x\":[").replace("\"registers\":{",
                        "\"registers\":3,\"y\":{")), "the detunes, then the registers");
        assertEquals("detunes is {\"name\":\"x\"}" + array, wrong(SIXTEEN.replace(
                "\"detunes\":[", "\"detunes\":{\"name\": \"x\"},\"x\":[")));
        assertEquals("entries is null" + array, wrong(SIXTEEN.replace(
                "{\"name\":\"flat\",\"entries\":[0,0,0]}", "4")));
        assertEquals("entries is 0" + array, wrong(SIXTEEN.replace("[0,0,0]", "0")));
        assertEquals("name is 5, and this form requires a text", wrong(SIXTEEN.replace(
                "\"down, up\"", "5").replace("[-12,0,12]", "[\"x\"]")),
                "the name, then the entries");
        assertEquals("a\\nb at entry 1 is null" + whole, wrong(SIXTEEN.replace("down, up",
                "a\\nb").replace("[-12,0,12]", "[-12,null,1.5]")));
        for (String column : List.of("note", "detune")) {
            String cells = column.equals("note") ? "[5000,-2,5100,-4]" : "[2,-7]";
            String key = "\"" + column + "\":";
            String named = "Timer D's " + column;
            assertEquals(named + " is 1, and this form requires a column",
                    wrong(SIXTEEN.replace(key + cells, key + "1")));
            assertEquals(named + " is 7 values long, and the tune has 8 rows",
                    wrong(SIXTEEN.replace(key + cells, key + "[2,-6]")));
            assertEquals(named + " at row 7 is \"x\"" + whole,
                    wrong(SIXTEEN.replace(key + cells, key + "[2,-6,\"x\"]")));
            assertEquals("row 7 stops Timer D and sets " + column
                    + ", and a stop sets no field", wrong(SIXTEEN.replace(key + cells,
                            key + "[2,-6,0]")));
        }
        assertEquals("Timer D's note at row 0 is 1.5" + whole, wrong(SIXTEEN.replace(
                "[5000,-2,5100,-4],\"detune\":[2,-7],\"stop\":[-7,1]",
                "[1.5,-7],\"detune\":[1.5,-7],\"stop\":[2,-7]")), "the note, the detune and"
                + " then the stop");
    }

    // -------------------- the level part and the shape part, version 17

    /** A tune of six rows with an effect on {@code pitchToneA} and one on
     *  {@code pitchBuzzer}. The rows set a level part, a shape part, both with
     *  the part of R8, and a part of 0. */
    private static final String SEVENTEEN = """
            {"format":"ymxs","version":17,"tunes":[{"title":"parts","composer":"",
            "writer":"t","rate":50,"rows":6,"repeat":0,
            "sources":[{"name":"triangle","repeat":0,"values":[0,1,2,1]},
            {"name":"buzzer","repeat":0,"values":[[0,0],[1,1],[2,0]]}],
            "transformations":[{"name":"half","entries":[0,0,1]},
            {"name":"shapes","entries":[8,10]}],
            "toneScale":{"period":268369920,"octave":512},
            "buzzerScale":{"period":2147483647,"octave":16384},
            "detunes":[{"name":"two","entries":[0,12]},
            {"name":"three","entries":[-1,0,1]}],
            "registers":{"r7":[56,-5]},
            "timerA":{"source":[1,-5],"target":[31,-5],"prescaler":[50,-5],
            "count":[60,-5],"timerReset":[1,-5],"placeReset":[1,-5],
            "mapping":{"r8":[-1,2,-4],"level":[1,1,0,-3],"shape":[-1,2,-2,0,-1]},
            "note":[700,-5],"detune":[1,-1,2,-3],"stop":[-5,1]},
            "timerD":{"source":[2,-5],"target":[34,-5],"prescaler":[50,-5],
            "count":[61,-5],"timerReset":[1,-5],"placeReset":[1,-5],
            "mapping":{"level":[-1,1,-4],"shape":[2,-5]},
            "note":[5000,-5],"detune":[2,-5],"stop":[-5,1]}}]}""";

    private static final Change UNCHANGED = change(null, -1, null, -1, -1, false, false);

    /** The tune of {@link #SEVENTEEN}. */
    static Tune parts() {
        Source triangle = Tunes.repeating("triangle", List.of(0, 1, 2, 1), 0);
        Source buzzer = new Source("buzzer", Tunes.repeating(List.of(List.of(0, 0),
                List.of(1, 1), List.of(2, 0)), 0));
        Tune pitches = pitches();
        return new Tune(new Metadata("parts", "", "t"), 50, List.of(triangle, buzzer),
                List.of(new Transformation("half", List.of(0, 0, 1)),
                        new Transformation("shapes", List.of(8, 10))),
                Tunes.repeating(List.of(
                        acting(Map.of(Register.R7, 56), Map.of(
                                Timer.A, starts(1, 31, through(change(Prescaler.BY_50, 60,
                                        null, 700, 1, true, true), Map.of(), 1, -1)),
                                Timer.D, starts(2, 34, through(change(Prescaler.BY_50, 61,
                                        null, 5000, 2, true, true), Map.of(), -1, 2)))),
                        acting(Map.of(), Map.of(
                                Timer.A, through(UNCHANGED, Map.of(Register.R8, 2), 1, 2),
                                Timer.D, through(UNCHANGED, Map.of(), 1, -1))),
                        acting(Map.of(), Map.of(Timer.A, through(change(null, -1, null, -1, 2,
                                false, false), Map.of(), 0, -1))),
                        Tunes.EMPTY,
                        acting(Map.of(), Map.of(Timer.A, through(UNCHANGED, Map.of(), -1, 0))),
                        acting(Map.of(), Map.of(Timer.A, Tunes.STOP, Timer.D, Tunes.STOP))),
                        0), pitches.toneScale(), pitches.buzzerScale(),
                List.of(new Detune("two", List.of(0, 12)),
                        new Detune("three", List.of(-1, 0, 1))));
    }

    /** The change with this mapping, level part and shape part. A -1 leaves a
     *  part out. */
    private static Change through(Change change, Map<Register, Integer> mapping, int level,
                                  int shape) {
        return new Change(change.prescaler(), change.count(), mapping, change.cut(),
                change.note(), change.detune(), value(level), value(shape),
                change.timerReset(), change.placeReset());
    }

    /** The columns {@code level} and {@code shape} of {@code mapping} come
     *  after those of the registers. A row that sets only one of the two is a
     *  change (json.md 6.2, 6.7). */
    @Test
    void theLevelPartAndTheShapePartCrossTheForm() {
        assertEquals(Tunes.multi(parts()), Text.read(SEVENTEEN));
        String text = Text.write(Tunes.multi(parts()));
        assertEquals(SEVENTEEN.replaceAll("\\s+", ""), text.replaceAll("\\s+", ""));
        assertEquals(text, Text.write(Text.read(text)));
        assertTrue(text.contains("""
                        "mapping": {
                          "r8": [-1,2,-4],
                          "level": [1,1,0,-3],
                          "shape": [-1,2,-2,0,-1]
                        },
                """), text);
    }

    /** A multi is of version 17 where a row sets a level part or a shape part,
     *  also to 0, and otherwise of version 15 or 16 (json.md 2.1). A file of
     *  version 17 without these reads as the same file of that version. */
    @Test
    void onlyAMultiWithALevelPartOrAShapePartIsOfVersion17() {
        assertEquals(Text.write(Text.read(FIFTEEN)), Text.write(Text.read(FIFTEEN.replace(
                "\"version\":15", "\"version\":17"))));
        assertEquals(Text.write(Text.read(SIXTEEN)), Text.write(Text.read(SIXTEEN.replace(
                "\"version\":16", "\"version\":17"))));
        Tune mapped = Lists.withRows(claims(), List.of(acting(Map.of(), Map.of(Timer.D,
                Tunes.remap(Map.of(Register.R8, 0))))));
        assertEquals(Json.ONE_COLUMN, Json.version(Tunes.multi(mapped)));
        assertEquals(Json.PITCHES, Json.version(new Multi(List.of(mapped, pitches()))));
        Change level = through(UNCHANGED, Map.of(), 0, -1);
        Change shape = through(UNCHANGED, Map.of(), -1, 0);
        for (Operation one : List.of(level, shape, starts(1, 8, level), starts(1, 34, shape))) {
            Multi multi = new Multi(List.of(pitches(), Lists.withRows(claims(), List.of(
                    acting(Map.of(), Map.of(Timer.D, one)))), mapped));
            assertEquals(Json.PITCH_PARTS, Json.version(multi), one.toString());
            assertTrue(Text.write(multi).contains("\"version\": 17,"), one.toString());
        }
    }

    /** Before version 17 {@code level} and {@code shape} are unknown columns
     *  of {@code mapping}. A reader skips them there, as each unknown key
     *  (json.md 2.2, 2.4). */
    @Test
    void aFileBeforeVersion17HasNoLevelPartAndNoShapePart() {
        String mapping = "\"mapping\":{\"r8\":[0,-2]},\"stop\"";
        String parts = "\"mapping\":{\"level\":7,\"r8\":[0,-2],\"shape\":{}},\"stop\"";
        for (int version = 13; version <= 17; version++) {
            String text = THIRTEEN.replace("\"version\":13", "\"version\":" + version);
            String with = text.replace("\"stop\"", parts);
            if (version < 17) {
                assertEquals(Text.read(text.replace("\"stop\"", mapping)), Text.read(with));
            } else {
                assertEquals("Timer A's mapping level is 7, and this form requires a column",
                        wrong(with));
            }
        }
    }

    /** Each error of the form in a column {@code level} or {@code shape}. In
     *  a row they are read after the registers, and in this order (json.md 6.7,
     *  7.1, 8.1). A transformation that the tune does not have is an error of
     *  the structure (8.3). */
    @Test
    void eachErrorOfALevelPartOrAShapePartIsItsLine() {
        String whole = ", and this form requires a whole number";
        for (String column : List.of("level", "shape")) {
            String key = "\"" + column + "\":";
            String cells = key + (column.equals("level") ? "[1,1,0,-3]" : "[-1,2,-2,0,-1]");
            String named = "Timer A's mapping " + column;
            assertEquals(named + " is 1, and this form requires a column",
                    wrong(SEVENTEEN.replace(cells, key + "1")));
            assertEquals(named + " is 5 values long, and the tune has 6 rows",
                    wrong(SEVENTEEN.replace(cells, key + "[2,-4]")));
            assertEquals(named + " at row 5 is \"x\"" + whole,
                    wrong(SEVENTEEN.replace(cells, key + "[2,-4,\"x\"]")));
            assertEquals("row 5 stops Timer A and sets mapping, and a stop sets no field",
                    wrong(SEVENTEEN.replace(cells, key + "[2,-4,0]")));
            assertEquals("tune 1: row 3: Timer A: a mapping through transformation 3, and the"
                    + " tune has 2", wrong(SEVENTEEN.replace(cells, key + "[1,-1,0,3,0,-1]")));
        }
        String parts = "\"r8\":[-1,2,-4],\"level\":[1,1,0,-3],\"shape\":[-1,2,-2,0,-1]";
        String row = "Timer A's mapping %s at row 1 is 1.5" + whole;
        assertEquals(row.formatted("r8"), wrong(SEVENTEEN.replace(parts,
                "\"shape\":[-1,1.5,-4],\"level\":[-1,1.5,-4],\"r8\":[-1,1.5,-4]")));
        assertEquals(row.formatted("level"), wrong(SEVENTEEN.replace(parts,
                "\"shape\":[-1,1.5,-4],\"level\":[-1,1.5,-4]")));
        assertEquals(row.formatted("shape"), wrong(SEVENTEEN.replace(parts,
                "\"shape\":[-1,1.5,-4]").replace("\"note\":[700,-5]", "\"note\":[-1,1.5,-4]")),
                "the mapping, then the note");
    }
}
