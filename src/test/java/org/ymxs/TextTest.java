package org.ymxs;

import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * JSON against the structure: every tune under {@code doc/tunes} read and
 * written back, and a tune built here containing all three shapes of
 * effect.
 */
final class TextTest {

    /** What the tunes under {@code doc/tunes} come to, read back so that
     *  a tune added or a form changed fails here: the starts, the changes
     *  of the prescaler and the count, of the mapping and of the cut, and
     *  the stops. */
    private static final int STARTS = 185;
    private static final int RETUNES = 77;
    private static final int STOPS = 170;
    private static final int REMAPS = 15;
    private static final int RECUTS = 10;

    private static List<Path> tunes() throws IOException {
        try (Stream<Path> at = Files.list(Path.of("doc/tunes"))) {
            return at.filter(one -> one.toString().endsWith(".json")).sorted().toList();
        }
    }

    /** A byte order mark at the start of a file is skipped (json.md 1.3),
     *  one mark alone, and a mark in a name is a character of the name. */
    @Test
    void aByteOrderMarkAtTheStartIsSkipped() throws IOException {
        String said = Files.readString(Path.of("doc/tunes/example.json"));
        Multi read = Text.read(said);
        assertEquals(read, Text.read("\uFEFF" + said));
        assertEquals(List.of(read), Text.readAll("\uFEFF" + said));
        assertThrows(IllegalArgumentException.class, () -> Text.read("\uFEFF\uFEFF" + said));
        assertEquals("this is not JSON: EOF", assertThrows(IllegalArgumentException.class,
                () -> Text.read("\uFEFF")).getMessage());
        String title = read.tunes().get(0).title();
        assertEquals("\uFEFF" + title, Text.read(said.replace('"' + title + '"',
                "\"\uFEFF" + title + '"')).tunes().get(0).title());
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
                            }
                            case YMXS.Stop ignored -> stops++;
                        }
                    }
                }
            }
        }
        assertEquals(3336, rows, "the rows of the tunes under doc/tunes");
        assertEquals(STARTS, starts, "their starts");
        assertEquals(RETUNES, retunes, "their changes of the count");
        assertEquals(STOPS, stops, "their stops");
        assertEquals(REMAPS, remaps, "their changes of the mapping");
        assertEquals(RECUTS, recuts, "their changes of the cut");
    }

    /** A tune with all three shapes in it, written and read back. */
    @Test
    void everyShapeSurvivesTheRoundTrip() {
        Source square = Tunes.repeating("square 15", List.of(15, 0), 0);
        Source drum = Tunes.once("drum", List.of(8, 12, 15, 13, 5));
        Source buzzer = Tunes.repeating("buzzer", List.of(10), 0);
        List<Row> rows = new ArrayList<>();
        rows.add(Tunes.EMPTY);
        // every register a row sets, at the largest value that fits it
        Map<Register, Integer> all = new java.util.EnumMap<>(Register.class);
        for (Register register : Register.values()) {
            all.put(register, Chip.most(register));
        }
        rows.add(Tunes.row(all));
        // and at 0, which is a value like any other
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
        assertThrows(IllegalArgumentException.class,
                () -> Text.read("{\"format\":\"ymxr\",\"version\":1,\"tunes\":[]}"));
        assertThrows(IllegalArgumentException.class,
                () -> Text.read("{\"format\":\"ymxs\",\"version\":99,\"tunes\":[]}"));
    }

    /** A source of several values a row, the shape json.md 4.1 defines
     *  for a target that writes several registers: the rows are arrays
     *  where the source has two or three values, a bare number where it
     *  has one, and the two read back as the records they were. */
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

    /** A file of the version before this one, which a reader reads
     *  beside it: the shapes of version 3 alone, and a row of several
     *  values or a target above 13 in one is an error of the form
     *  (json.md 2.4). */
    @Test
    void theVersionBeforeThisOneIsRead() {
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
        assertTrue(Text.write(read).contains("\"version\": " + Json.VERSION),
                "a writer writes this version: " + Text.write(read));
        String wide = three.replace("\"values\":[13,0]", "\"values\":[[13,1],[0,1]]")
                .replace("\"target\":[8,-1]", "\"target\":[14,-1]");
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(wide)).getMessage());
        assertTrue(said.contains("version 3 has one value a row"), said);
        String target = three.replace("\"target\":[8,-1]", "\"target\":[14,-1]");
        String on = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(target)).getMessage());
        assertTrue(on.contains("target 14, and version 3 reaches 0 to 13"), on);
        String later = three.replace("\"version\":3", "\"version\":16");
        String other = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(later)).getMessage());
        assertEquals("version 16, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14 or 15",
                other);
    }

    /** A start's deferral is a column of version 5: a reader of a file of
     *  version 4 skips the column and reads every start with it clear, and
     *  in a file of version 5 a start requires it (json.md 2.4, 6.2). */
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

    /** The deferral of the start on Timer A at row {@code at} of the
     *  tune. */
    private static boolean deferred(Tune tune, int at) {
        return start(tune, at).deferred();
    }

    /** The start on Timer A at row {@code at} of the tune. */
    private static Start start(Tune tune, int at) {
        if (!(tune.table().rows().get(at).operations().get(Timer.A) instanceof Start start)) {
            throw new AssertionError("row " + at + " starts Timer A");
        }
        return start;
    }

    /** A source whose rows differ in width is an error of the form, and in
     *  a file of version 12 or before so is one whose width differs from
     *  its target's registers (json.md 4.2, 8.1): the second is one
     *  unprefixed line, raised as the start is read. In a file of this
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

    /** The transformations of a tune built here in the order of SPEC.md
     *  1.9 of version 12: the rows from row 0, the timers A to D within a
     *  row, the parts of a mapping in register order, each new one
     *  appended; equal entries under another name are another
     *  transformation, and JSON lists them in the order of the tune's list
     *  and writes a part of each register some row sets a column of the
     *  mapping object (json.md 3.8, 6.7). */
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

    /** A table of 16 entries and one of 256 under one name are two
     *  transformations, and JSON lists both, 1 and 2 (SPEC.md 3.6.2,
     *  json.md 3.8). */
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

    /** The fade of SPEC.md 3.6.5: sixteen changes of the part of R8
     *  through V15 to V0, the mapping an object of one key a line and its
     *  column 20 values a line (json.md 9.2). */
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

    /** A start of setVoiceA that maps its volume alone: R8 through V5,
     *  and the parts of R0 and R1 the identity the timer keeps (SPEC.md
     *  3.6.5). */
    @Test
    void aStartMapsTheVolumeOfAVoiceAlone() {
        Tune wide = Fade.wide();
        String flat = Text.write(Tunes.multi(wide)).replaceAll("\\s+", " ");
        assertTrue(flat.contains("\"target\": [17,-1]"), flat);
        assertTrue(flat.contains("\"mapping\": { \"r8\": [1,-1] }"), flat);
        assertTrue(flat.contains("\"values\": [[28,1,15],[214,0,12]]"), flat);
        assertEquals(Tunes.multi(wide), Text.read(Text.write(Tunes.multi(wide))));
    }

    /** The layout of json.md 9 for a tune with a transformation, a start
     *  through it and a change of the mapping: the entries 20 a line at the
     *  indent of depth 6, the transformation one line, the mapping an
     *  object of one key a line, a column a register some row sets a part
     *  of, and a column a field some row sets. */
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

    /** A part of the identity is a part a row sets, written 0 in the
     *  column of its register and read back as 0 (json.md 6.7). */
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

    /** 256 entries of key divided by 2, as a JSON array. */
    private static String half() {
        List<String> entries = new ArrayList<>();
        for (int key = 0; key < 256; key++) {
            entries.add(String.valueOf(key / 2));
        }
        return "[" + String.join(",", entries) + "]";
    }

    /** A tune of version 7: a start on setR8 through transformation 1 and
     *  a remap of the mapping of no parts. */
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

    /** The line {@code text} is turned away with. */
    private static String wrong(String text) {
        return String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Text.read(text)).getMessage());
    }

    /** A start of a file of version 7 sets the part of every register of
     *  its target, part i of its mapping for register i, the identity
     *  where its mapping is 0; a remap sets part i for register i of the
     *  target of each start on its timer, and a remap on a timer no row
     *  starts a source on sets no part, and the row leaves that timer
     *  (json.md 2.4). */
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

    /** Each condition of json.md 8.1 that version 7 adds, as its line, in
     *  the order of json.md 7.1 steps 6 and 8. */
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

    /** A transformation the mapping of no row uses is an error of the
     *  form, after the line of an unstarted source (json.md 6.9, 8.1). */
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
     * A name with a line feed or a carriage return in it is in a line with
     * each as the two characters {@code \n} or {@code \r}, so the line is
     * one line (json.md 8.1, 8.3). The file has the name with the same two
     * characters, the escape of JSON, so {@code name} below is the name in
     * the file and in the line.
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

    /** X of a line is the value as JSON text, each number in it as
     *  written in the file (json.md 8.1): the parser's node writes
     *  {@code 1e1} as {@code 10.0}, {@code 1.50} as {@code 1.5} and
     *  {@code -0} as {@code 0}. An object's members are in file order, the
     *  last of two of one name at the place of the first. */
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

    /** An error of a transformation is an error of the structure, under
     *  the number of the transformation, and a reader reads any number of
     *  entries, 0 included (SPEC.md 1.12, json.md 3.7, 8.3). */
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

    /** A source value above the last key of a table of 16 entries is an
     *  error of the structure: the key 16 through entries of keys 0 to 15
     *  (SPEC.md 3.6.5). */
    @Test
    void aKeyAboveTheLastKeyOfATableOf16EntriesIsAnErrorOfTheStructure() {
        String sixteen = SEVEN.replace("\"entries\":" + half(),
                "\"entries\":[0,0,1,1,2,2,3,3,4,4,5,5,6,6,7,7]");
        assertEquals(16, Text.read(sixteen).tunes().get(0).transformations().get(0)
                .entries().size(), "13 and 0 are keys of 0 to 15");
        assertEquals("tune 1: row 0: Timer A: a source on setR8 whose row 0 is 16, and a key"
                + " is 0 to 15", wrong(sixteen.replace("[13,0]", "[16,0]")));
    }

    /** A file of version 6 reads as before: its transformations and its
     *  mapping column are skipped, every start sets the identity for every
     *  register of its target, and shape 3 is an error of the form (json.md
     *  2.4). */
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

    /** A tune of a start of a wave of six rows under the cut of rows 1 to
     *  3, a recut to rows 2 to 5, and a stop. */
    static Tune cuts() {
        Source wave = Tunes.repeating("wave", List.of(0, 5, 10, 15, 10, 5), 0);
        return Lists.tune("cut", "", "a test", 50, Tunes.once(List.of(
                new Row(Map.of(), Map.of(Timer.A, Lists.starting(Tunes.setting(Register.R8), wave, Prescaler.BY_4, 100, true, true, false, Map.of(), new Cut(1, 3))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.recut(new Cut(2, 5))), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()))));
    }

    /** A tune of three rows that plays once: copy from frame on setVoiceB
     *  on Timer A, through a mapping of the volume, and a square on Timer B,
     *  source 1 of the tune, each start setting the part of every register
     *  of its target as a start of version 9 does. */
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

    /** {@link #copies} in a file of version 9, the shape layout: the
     *  first version with copy from frame. */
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

    /** Copy from frame is source 0 of a start, and a file of version 8 or
     *  before has none (json.md 2.4, 6.1, 8.1). */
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

    /** The cut of a start and of a change are the columns {@code first}
     *  and {@code last}, -1 where the row leaves the cut, and a cut is the
     *  two together (json.md 6.1, 6.2). */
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

    /** {@code doc/tunes/example.json} in a file of version 7, the shape
     *  layout without a cut: a start, a retune and a stop. */
    private static final String EXAMPLE_SEVEN = """
            {"format":"ymxs","version":7,"tunes":[{"title":"Four rows, one square",
            "composer":"","writer":"by hand","rate":50,"rows":4,"repeat":0,
            "sources":[{"name":"square 13","repeat":0,"values":[13,0]}],
            "transformations":[],"registers":{"r0":[163,142,251,89],"r1":[2,12,4,2],
            "r2":[238,-1,-1,-1],"r7":[56,49,-1,56],"r8":[-1,-1,-1,12]},
            "timerA":{"shape":[0,1,-1,2],"target":[8,-1,-1,-1],"source":[1,-1,-1,-1],
            "prescaler":[50,50,-1,-1],"count":[60,61,-1,-1],"timerReset":[1,0,-1,-1],
            "placeReset":[1,0,-1,-1],"deferred":[0,-1,-1,-1],
            "mapping":[0,-1,-1,-1]}}]}""";

    /** A file of version 7 has no cut: a reader reads every start under the
     *  whole table of its source, a start sets every field, a retune is a
     *  change of the prescaler and the count, and a shape of 4 is an error
     *  of the form (json.md 2.4, 8.1). */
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

    /** A tune of version 13: a start of a square on R8 at row 0, a change of
     *  the count at row 1, and a stop at row 2, each timer column a field. */
    private static final String THIRTEEN = """
            {"format":"ymxs","version":13,"tunes":[{"title":"","composer":"",
            "writer":"t","rate":50,"rows":3,"repeat":0,
            "sources":[{"name":"square","repeat":0,"values":[13,0]}],
            "transformations":[],"registers":{"r7":[56,-1,-1]},
            "timerA":{"source":[1,-1,-1],"target":[8,-1,-1],"prescaler":[50,-1,-1],
            "count":[60,61,-1],"timerReset":[1,-1,-1],"placeReset":[1,-1,-1],
            "stop":[-1,-1,1]}}]}""";

    /** The tune of {@link #THIRTEEN}, with {@code change} at row 1, or a
     *  row that leaves the timer where it is null. */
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

    /** A row of version 13 starts where {@code source} is other than -1,
     *  stops where {@code stop} is 1, changes where another column is other
     *  than -1, and leaves the timer where every column is -1; an absent
     *  column is -1 at every row, and {@code shape} is a key a reader skips
     *  (json.md 2.2, 6.1, 6.2). */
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

    /** Each error of the form of a timer object of version 13 is its line,
     *  the columns read in the order of json.md 6.1, then the row (json.md
     *  6.2, 8.1). */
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
        assertEquals("no target 31: a tune reaches 0 to 30",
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

    /** A file of this version lists its sources and its transformations as
     *  the tune does, in file order: a source no row starts and a
     *  transformation no part selects are read into the tune and written
     *  back, and a start and a part select them by number (SPEC.md 1.9,
     *  json.md 3.4). */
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

    /** A start whose target is -1 runs on the target its timer keeps, and
     *  where the timer keeps none it is an error of the structure; an
     *  emitter writes -1 for a start of no target (SPEC.md 1.7, json.md
     *  6.2). */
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

    /** The mapping of a timer object of this version is an object of a
     *  column a register, {@code r0} to {@code r13}, each the number of the
     *  part a row sets and -1 where it leaves it, read in register order
     *  between {@code deferred} and {@code first}; a key other than those
     *  is skipped, and a part outside the transformations of the tune is an
     *  error of the structure (json.md 6.7, 8.1). */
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

    /** A start of no prescaler or no count reads the one its timer keeps,
     *  and where it keeps none the start is an error of the structure, as is
     *  a change of no field and no reset (SPEC.md 1.11, json.md 8.3). */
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

    /** {@code text} with each element -n below -1 of an array written as n
     *  elements of -1, the cells of its runs (json.md 1.9). */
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

    /** A tune of version 15 of six rows with a run in every kind of column
     *  of runs: a register, a sync length, each column of a timer object and
     *  a column of its mapping. Timer A starts at row 0, changes its
     *  prescaler and its count at row 2 and its mapping at row 3, starts
     *  again, deferred, at row 4 and stops at row 5; the column of syncs is
     *  0 and 1 without runs. */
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

    /** An element -n of a column of {@code registers}, of {@code syncSteps},
     *  of a timer object and of its mapping is n cells of -1, and an emitter
     *  emits each run of cells of -1 as one element, so the tune read from
     *  its runs or from its cells writes the one text (json.md 1.9). */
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

    /** A column of runs alone is a column of -1, as an absent column is,
     *  and an emitter leaves it out (json.md 1.9, 5.2, 5.5, 6.1). */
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

    /** The cells of a column, its runs read, are R in number: a run past the
     *  last row, or a column of fewer cells, is the line of its length, L the
     *  cells once its runs are read, and an element that is not a whole
     *  number is the line of the row of its cell (json.md 1.9, 8.1). */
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

    /** A column of syncs is 0 and 1 without runs, and a column of a file of
     *  version 12 or before has an element a cell: there a value below -1 is
     *  read as that version reads it (json.md 1.9, 5.3, 5.4). */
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

    /** A run is one element of the layout of json.md 9.6: a column wraps
     *  after every twentieth element. */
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

    /** A tune that syncs: voice A at row 0, voices B and C at row 2, and
     *  copy from frame on {@code syncToneA} on Timer A from row 1, which
     *  sets the identity for R0 and R1 as a start of version 10 does. */
    static Tune syncs() {
        Start start = Lists.copying(Tunes.target(25), Prescaler.BY_4, 100, true, true, false,
                Lists.identity(Tunes.target(25)), new Cut(0, 0));
        return Lists.tune("syncs", "", "TextTest", 50, Tunes.repeating(List.of(
                new Row(Map.of(Register.R0, 100, Register.R1, 1, Register.R7, 56), Map.of(),
                        Set.of(Voice.A), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, start), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(Register.R2, 50), Map.of(), Set.of(Voice.B, Voice.C), Map.of(), Set.of(), Set.of())), 0));
    }

    /** A row's syncs are {@code syncs}, a column of 0 and 1 for each voice
     *  some row syncs, and the targets {@code syncToneA} to {@code
     *  syncToneC} are 25 to 27; in a file of version 9 or before each is an
     *  error of the form (json.md 2.4, 5.4, 6.2). */
    @Test
    void aSyncCrossesTheForm() {
        String text = Text.write(Tunes.multi(syncs()));
        assertTrue(text.contains("\"syncs\": {"), text);
        assertTrue(text.contains("\"a\": [1,0,0],"), text);
        assertTrue(text.contains("\"c\": [0,0,1]"), text);
        assertTrue(text.contains("\"target\": [-1,25,-1],"), text);
        assertEquals(Tunes.multi(syncs()), Text.read(text), "the text reads back");
        String nine = expanded(text).replace("\"version\": " + Json.VERSION, "\"version\": 9");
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

    /** {@link #syncs} with the sync lengths its rows set: 2 steps of voice
     *  A on row 1, where copy from frame on syncToneA starts, which voice A
     *  keeps after it, and 3 of voice B and 8 of voice C on row 2, which
     *  syncs them at its frame. */
    static Tune syncSteps() {
        List<Row> rows = syncs().table().rows();
        return Lists.tune("sync lengths", "", "TextTest", 50, Tunes.repeating(List.of(
                rows.get(0),
                new Row(rows.get(1).registers(), rows.get(1).operations(), Set.of(),
                        Map.of(Voice.A, 2), Set.of(), Set.of()),
                new Row(rows.get(2).registers(), Map.of(), Set.of(Voice.B, Voice.C),
                        Map.of(Voice.B, 3, Voice.C, 8), Set.of(), Set.of())), 0));
    }

    /** The sync lengths a row sets are {@code syncSteps}, a column for each
     *  voice some row sets a length of, -1 where the row leaves it; a row
     *  that sets a length of 1 has 1. In a file of version 11 or before it is
     *  an error of the form, and a value outside 1 to 16 an error of the
     *  structure (json.md 2.4, 5.5). */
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
        String eleven = expanded(text).replace("\"version\": " + Json.VERSION,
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

    /** A tune of version 12 of four rows repeating to row 1, with the sync
     *  lengths of voice A at its rows 2, 2, 2 and 3 and of voice C 1, 1, 1
     *  and 5 (json.md 5.5). */
    static final String TWELVE_STEPS = """
            {"format":"ymxs","version":12,"tunes":[{"title":"t","composer":"",
            "writer":"TextTest","rate":50,"rows":4,"repeat":1,"sources":[],
            "transformations":[],"registers":{"r7":[56,-1,-1,-1]},
            "syncSteps":{"a":[2,2,2,3],"c":[1,1,1,5]}}]}""";

    /** The tune of {@link #TWELVE_STEPS}: each row sets the length of a voice
     *  where it differs from its length at the row before, row 0 from 1, and
     *  the repeat row also where it differs from its length at the last row,
     *  voice C's 1 there. */
    static Tune twelveSteps() {
        return new Tune("t", "", "TextTest", 50, List.of(), List.of(), Tunes.repeating(List.of(
                new Row(Map.of(Register.R7, 56), Map.of(), Set.of(), Map.of(Voice.A, 2), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(), Set.of(), Map.of(Voice.A, 2, Voice.C, 1), Set.of(), Set.of()),
                Tunes.EMPTY,
                new Row(Map.of(), Map.of(), Set.of(), Map.of(Voice.A, 3, Voice.C, 5), Set.of(), Set.of())), 1));
    }

    /** A file of version 12 has the sync length of each voice at each row,
     *  and reads as the lengths the rows set, so each frame has the length of
     *  its row in every pass; the repeat row sets the length of a voice that
     *  differs at the last row (json.md 5.5). */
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

    /** A file of version 11 has a row's even syncs as {@code evenSyncs}, a
     *  column of 0 and 1 for each voice, each 1 a sync length of 2 at the
     *  row, read as a file of version 12 is; in a file of another version
     *  it is an error of the form (json.md 2.4, 5.5). */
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

    /** A start of a whole period on {@code syncVoiceA}: a source of three
     *  values a row on Timer A from row 0 with {@code timerReset} set, so
     *  step 3 starts a whole period and step 5 syncs voice A, at the length 4
     *  row 0 sets (SPEC.md 3.9.5, 4.3); row 1 changes the count and leaves
     *  the length, and row 2 sets it to 1 and stops the timer. */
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

    /** The targets of a voice's period and its volume after a sync are 28
     *  to 30, and a file of version 12 or before reaches 0 to 27 (json.md
     *  2.4, 6.6). */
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

    /** A sync target reads the row of a tone target: a source of one value
     *  a row on {@code syncToneA} is the error of a width (json.md 8.1). */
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

    /** {@link #THIRTEEN} at version 14, with a claim of Timer A at row 0
     *  and its restore at row 2, and a claim and a restore of Timer D at
     *  row 1, a timer of no operation. */
    private static final String FOURTEEN = """
            {"format":"ymxs","version":14,"tunes":[{"title":"","composer":"",
            "writer":"t","rate":50,"rows":3,"repeat":0,
            "sources":[{"name":"square","repeat":0,"values":[13,0]}],
            "transformations":[],"registers":{"r7":[56,-1,-1]},
            "timerA":{"source":[1,-1,-1],"target":[8,-1,-1],"prescaler":[50,-1,-1],
            "count":[60,61,-1],"timerReset":[1,-1,-1],"placeReset":[1,-1,-1],
            "stop":[-1,-1,1],"claim":[1,-1,-1],"restore":[-1,-1,1]},
            "timerD":{"claim":[-1,1,-1],"restore":[-1,1,-1]}}]}""";

    /** The tune of {@link #FOURTEEN} at version 15, its claims and its
     *  restores in one column a timer. */
    private static final String FIFTEEN = FOURTEEN
            .replace("\"version\":14", "\"version\":15")
            .replace("\"claim\":[1,-1,-1],\"restore\":[-1,-1,1]",
                    "\"claimRestore\":[1,-1,2]")
            .replace("\"claim\":[-1,1,-1],\"restore\":[-1,1,-1]",
                    "\"claimRestore\":[-1,3,-1]");

    /** The tune of {@link #FOURTEEN} and of {@link #FIFTEEN}. */
    static Tune claims() {
        Tune tune = thirteen(new Change(Optional.empty(), OptionalInt.of(61), Map.of(),
                Optional.empty(), false, false));
        List<Row> rows = tune.table().rows();
        return Lists.withRows(tune, List.of(
                claiming(rows.get(0), Set.of(Timer.A), Set.of()),
                claiming(rows.get(1), Set.of(Timer.D), Set.of(Timer.D)),
                claiming(rows.get(2), Set.of(), Set.of(Timer.A))));
    }

    /** {@code row} with these claims and these restores. */
    static Row claiming(Row row, Set<Timer> claims, Set<Timer> restores) {
        return new Row(row.registers(), row.operations(), row.syncs(), row.syncSteps(),
                claims, restores);
    }

    /** A row's claims and restores are the column {@code claimRestore} of a
     *  timer object, after {@code stop}, 1 for a claim plus 2 for a restore,
     *  emitted where some row claims or restores the timer; such a timer has
     *  a timer object whether or not a row acts on it (json.md 6.1, 6.3). */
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

    /** A file of version 14 has the claims and the restores of a timer in
     *  two columns, {@code claim} and {@code restore}, each 1 at a row that
     *  sets it, and reads as the tune of version 15 (json.md 2.4, 6.1). */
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

    /** A claim or a restore column of another version is an error of the
     *  form, {@code claim}, then {@code restore}, then {@code claimRestore}
     *  (json.md 2.4, 7.1, 8.1). */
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
    }

    /** A cell of {@code claimRestore} is 1, 2, 3 or -1, verified after the
     *  stop of its row, and the column has runs as every column of a timer
     *  object has (json.md 1.9, 6.4, 8.1). */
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

    /** An author and comments are optional texts: a file without them reads
     *  them empty, a file of any version reads them, and a value other than
     *  a text is an error of the form (json.md 3.1, 3.2, 8.1). */
    @Test
    void anAuthorAndCommentsAreOptionalTexts() {
        Tune tune = Text.read(SEVEN.replace("\"composer\":\"\"",
                "\"author\":\"Steen\",\"composer\":\"\",\"comments\":\"one\\ntwo\""))
                .tunes().get(0);
        assertEquals("Steen", tune.author(), "version 7 reads the author");
        assertEquals("one\ntwo", tune.comments(), "version 7 reads the comments");
        Tune plain = Text.read(SEVEN).tunes().get(0);
        assertEquals("", plain.author() + plain.comments(), "a file without them");
        assertEquals("author is 3, and this form requires a text", wrong(SEVEN.replace(
                "\"composer\":\"\"", "\"author\":3,\"composer\":\"\"")));
        assertEquals("comments is null, and this form requires a text", wrong(SEVEN.replace(
                "\"composer\":\"\"", "\"composer\":\"\",\"comments\":null")));
    }

}
