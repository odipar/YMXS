package org.ymxs;

import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Detune;
import org.ymxs.YMXS.Metadata;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * Tests CSV against JSON: a tune that is written as CSV and read again is the
 * same tune.
 */
final class CsvTest {

    private static List<Path> tunes() throws IOException {
        try (Stream<Path> at = Files.list(Path.of("doc/tunes"))) {
            return at.filter(one -> one.toString().endsWith(".json")).sorted().toList();
        }
    }

    @Test
    void everyTuneCrossesFromOneFormToTheOther() throws IOException {
        List<Path> tunes = tunes();
        assertTrue(tunes.size() >= 4, () -> "only " + tunes.size() + " tunes read");
        for (Path at : tunes) {
            Multi text = Text.read(Files.readString(at));
            assertEquals(text, Csv.read(Csv.write(text)),
                    at + " is not the multi it was, written as a table and read back");
        }
    }

    /** One byte order mark at the start of a file is skipped (csv.md 1.2). In
     *  a name it is a character like any other. */
    @Test
    void aByteOrderMarkAtTheStartIsSkipped() throws IOException {
        String said = Files.readString(Path.of("doc/tunes/example.csv"));
        Multi read = Csv.read(said);
        assertEquals(read, Csv.read("\uFEFF" + said));
        assertEquals("a row before any table opens: \uFEFF### multi", assertThrows(
                IllegalArgumentException.class, () -> Csv.read("\uFEFF\uFEFF" + said))
                .getMessage());
        String title = read.tunes().get(0).metadata().title();
        assertEquals("\uFEFF" + title, Csv.read(said.replace(title, "\uFEFF" + title))
                .tunes().get(0).metadata().title());
    }

    /** The file as a spreadsheet saves it: with a byte order mark, with
     *  commas that make every line as long as the longest, and with a
     *  carriage return before each line feed (csv.md 1.2 to 1.4). */
    private static String saved(String csv) {
        List<String> lines = csv.lines().toList();
        int most = lines.stream().mapToInt(one -> Csv.cells(one).size()).max().orElse(0);
        StringBuilder out = new StringBuilder("\uFEFF");
        for (String line : lines) {
            // a spreadsheet leaves out the quotes that a cell does not need
            List<String> cells = Csv.cells(line);
            out.append(cells.stream().map(one -> one.contains(",") || one.contains("\"")
                    ? '"' + one.replace("\"", "\"\"") + '"' : one)
                    .collect(Collectors.joining(",")))
                    .append(",".repeat(most - cells.size())).append("\r\n");
        }
        return out.toString();
    }

    @Test
    void aFileASpreadsheetSavedReadsAsTheFileItOpened() throws IOException {
        for (Path named : tunes()) {
            String csv = Csv.write(Text.read(Files.readString(named)));
            assertTrue(saved(csv).startsWith("\uFEFF### multi,,"), saved(csv));
            assertEquals(Csv.read(csv), Csv.read(saved(csv)), named.toString());
        }
    }

    /** In a file from a spreadsheet the row of a source without a name that
     *  plays once has only commas, and so has the row of a transformation
     *  without a name (csv.md 2.1). */
    @Test
    void aRowOfEmptyCellsIsTheRowOfASourceOrATransformation() {
        String unnamed = SEVEN.replace("name,repeat\nsquare,0\n", "name,repeat\n,\n")
                .replace("name\nhalf\n", "name\n\"\"\n");
        assertTrue(unnamed.contains("\n,\n") && unnamed.contains("\n\"\"\n"), unnamed);
        Tune tune = Csv.read(saved(unnamed)).tunes().get(0);
        assertEquals(Csv.read(unnamed).tunes().get(0), tune);
        assertEquals("", tune.transformations().get(0).name());
    }

    /** The commas after the name of a block are not part of the name, and one
     *  carriage return at the end of a line is not part of the line (csv.md
     *  1.4). */
    @Test
    void aHeadingLineEndsBeforeItsCommas() {
        assertEquals("a table with no name: ###,,", wrong("###,,\r\n"));
        assertTrue(wrong("### multi,format,,\r\n")
                .startsWith("the table name \"multi,format\" has a comma in it"));
        assertEquals("a row before any table opens: a\r", wrong("a\r\r\n"));
    }

    @Test
    void theCsvFormReadsBackAsItStands() throws IOException {
        for (String tune : List.of("circus", "vibrato")) {
            String csv = Files.readString(Path.of("doc/tunes/" + tune + ".csv"));
            assertEquals(csv, Csv.write(Csv.read(csv)), tune + " does not write back as it reads");
            assertEquals(Text.read(Files.readString(Path.of("doc/tunes/" + tune + ".json"))),
                    Csv.read(csv), "the two forms of " + tune + " read into one structure");
        }
    }

    @Test
    void aHashLineNamesATableAndTheLineAfterItNamesTheColumns() throws IOException {
        List<String> lines = Files.readString(Path.of("doc/tunes/circus.csv")).lines()
                .toList();
        List<String> named = lines.stream().filter(one -> one.startsWith("###"))
                .map(one -> one.substring(3).strip()).toList();
        assertEquals(List.of("multi", "tune", "comments", "registers"), named,
                "circus is rows and a comment, so those are the four tables it opens");
        int rows = lines.indexOf("### registers");
        assertEquals(List.of("row", "r0", "r1", "r2", "r3", "r4", "r5", "r6",
                "r7", "r8", "r9", "r10", "r11", "r12", "r13"),
                Csv.cells(lines.get(rows + 1)),
                "a row of a tune is a row here, with a column a register");
    }

    /** The name of a block and the names of its columns are on two lines, so
     *  that in a spreadsheet each name is above its column. */
    @Test
    void aColumnNameStandsOverTheCellsItNames() throws IOException {
        List<String> lines = Files.readString(Path.of("doc/tunes/circus.csv")).lines()
                .toList();
        for (int at = 0; at < lines.size(); at++) {
            if (!lines.get(at).startsWith("###")) {
                continue;
            }
            String named = lines.get(at).substring(3).strip();
            assertTrue(!named.contains(","), "a heading line names the table alone: " + named);
            int columns = Csv.cells(lines.get(at + 1)).size();
            for (int row = at + 2; row < lines.size() && !lines.get(row).isBlank(); row++) {
                assertEquals(columns, Csv.cells(lines.get(row)).size(),
                        named + ": a row has a cell a column, under the name of it");
            }
        }
    }

    @Test
    void aRowIsARowAndAnEmptyCellIsARegisterItDoesNotSet() throws IOException {
        List<String> rows = Files.readString(Path.of("doc/tunes/circus.csv")).lines()
                .dropWhile(one -> !one.startsWith("### registers"))
                .skip(2).takeWhile(one -> !one.isBlank()).toList();
        assertEquals(4, rows.size(), "one line a row that sets something");
        List<String> first = Csv.cells(rows.get(0));
        assertEquals("0", first.get(0), "the row");
        assertEquals("163", first.get(1), "R0");
        List<String> second = Csv.cells(rows.get(1));
        assertEquals("", second.get(1), "row 1 does not set R0, so its cell is empty");
        assertEquals("49", second.get(8), "and it does set R7");
    }

    @Test
    void eachSourceOpensATableOfItsOwn() {
        Tune tune = Lists.tune("", "", "", 50, Tunes.repeating(List.of(
                new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), Tunes.repeating("first", List.of(15, 0), 0), Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.D, Lists.start(Tunes.setting(Register.R9), Tunes.once("second", List.of(1, 2, 3)), Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of())), 0));
        List<String> named = Csv.write(Tunes.multi(tune)).lines()
                .filter(one -> one.startsWith("###"))
                .map(one -> one.substring(3).strip()).toList();
        assertEquals(List.of("multi", "tune", "source", "value", "source", "value",
                "registers", "timerA", "timerD"), named,
                "each source opens a table, and so does each timer a row uses");
        assertEquals(Tunes.multi(tune), Csv.read(Csv.write(Tunes.multi(tune))));
    }

    @Test
    void aTuneOpensItsOwnTablesAndTheNextTuneOpensTheNext() {
        Tune one = Lists.tune("one", "", "", 50, Tunes.repeating(List.of(Tunes.row(Map.of(Register.R0, 1))), 0));
        Tune two = Lists.tune("two", "", "", 60, Tunes.repeating(List.of(Tunes.row(Map.of(Register.R0, 2))), 0));
        Multi multi = new Multi(List.of(one, two));
        String csv = Csv.write(multi);
        assertEquals(2, csv.lines().filter(said -> said.equals("### tune")).count(),
                "one table a tune opens it");
        assertTrue(!csv.contains(",tune,"), "and a table needs no column for its tune");
        assertEquals(multi, Csv.read(csv));
    }

    @Test
    void aMultiOfSeveralTunesCrossesOverTuneByTune() throws IOException {
        Multi multi = Text.read(Files.readString(Path.of("doc/tunes/two-tunes.json")));
        assertEquals(2, multi.tunes().size());
        Multi back = Csv.read(Csv.write(multi));
        assertEquals(multi, back, "the multi is the multi it was");
        for (int at = 0; at < multi.tunes().size(); at++) {
            assertEquals(multi.tunes().get(at), back.tunes().get(at),
                    "tune " + (at + 1) + " is the tune it was");
        }
        assertTrue(!multi.tunes().get(0).equals(multi.tunes().get(1)),
                "and the two are not one tune written twice");
    }

    @Test
    void twoTunesMayNameOneSourceAndTheyStayApart() throws IOException {
        Multi multi = Text.read(Files.readString(Path.of("doc/tunes/two-tunes.json")));
        Source one = multi.tunes().get(0).sources().get(0);
        Source two = multi.tunes().get(1).sources().get(0);
        assertEquals(one.name(), two.name(), "both tunes call a source this");
        assertTrue(!one.equals(two), "and the two are not one source");
        assertEquals(225, Tunes.size(one));
        assertEquals(293, Tunes.size(two));

        Multi back = Csv.read(Csv.write(multi));
        assertEquals(one, back.tunes().get(0).sources().get(0),
                "a source belongs to the tune whose tables it is under, not to its name");
        assertEquals(two, back.tunes().get(1).sources().get(0));
    }

    @Test
    void theTablesOfOneTuneStandTogether() throws IOException {
        Multi multi = Text.read(Files.readString(Path.of("doc/tunes/two-tunes.json")));
        List<String> named = Csv.write(multi).lines().filter(one -> one.startsWith("###"))
                .map(one -> one.substring(3).strip()).toList();
        assertEquals(List.of("multi",
                "tune", "comments", "source", "value", "source", "value", "source",
                        "value", "registers", "timerD",
                "tune", "comments", "source", "value", "registers", "timerD"), named,
                "a tune opens its tables and the next tune opens the next");
    }

    @Test
    void aTimerHoldsWhatTheTextFormHoldsOfIt() {
        Source square = Tunes.repeating("square", List.of(15, 0), 0);
        Tune tune = Lists.tune("", "", "", 50, Tunes.repeating(List.of(
                new Row(Map.of(), Map.of(Timer.A, Lists.start(Tunes.setting(Register.R8), square, Tunes.retune(Prescaler.BY_4, 100, true, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.bend(Prescaler.BY_4, 90)), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of())), 0));
        List<String> rows = Csv.write(Tunes.multi(tune)).lines()
                .dropWhile(one -> !one.startsWith("### timerA"))
                .skip(2).takeWhile(one -> !one.isBlank()).toList();
        assertEquals(List.of(
                "0,1,8,4,100,1,1,,,0,1,",
                "1,,,4,90,,,,,,,",
                "2,,,,,,,,,,,1"),
                rows,
                "a source, a target, the two resets, the deferral, the mapping, the cut and"
                        + " the stop are the numbers JSON writes, and a cell is empty where"
                        + " that form writes -1");
        assertEquals(Tunes.multi(tune), Csv.read(Csv.write(Tunes.multi(tune))));
    }

    /** {@code deferred} came with version 5. In a file of version 4 the
     *  column is skipped, and no start is deferred (csv.md 3.10). */
    @Test
    void theDeferralIsACellOfThisVersion() {
        String five = """
                ### multi
                format,version,tunes
                ymxs,5,1

                ### tune
                title,composer,writer,rate,rows,repeat
                ,,t,50,2,0

                ### source
                name,repeat
                a tone,0

                ### value
                row,value
                0,13
                1,0

                ### timerA
                row,shape,source,target,prescaler,count,timerReset,placeReset,deferred
                0,0,1,8,50,60,1,1,0
                1,0,1,8,50,60,0,1,1
                """;
        Tune tune = Csv.read(five).tunes().get(0);
        assertTrue(deferred(tune, 1), "a start of version 5 reads its deferral");
        String written = Csv.write(Csv.read(five));
        assertTrue(written.contains("1,1,8,50,60,,1,1,r8:0,0,1,\n"),
                "the form writes the cell back: " + written);
        assertEquals(Csv.read(five), Csv.read(written), "the form crosses both ways");
        Tune four = Csv.read(five.replace("ymxs,5,1", "ymxs,4,1")).tunes().get(0);
        assertFalse(deferred(four, 1), "a start of version 4 reads with its deferral clear");
    }

    /** Whether the start on Timer A in row {@code at} is deferred. */
    private static boolean deferred(Tune tune, int at) {
        if (!(tune.table().rows().get(at).operations().get(Timer.A) instanceof Start start)) {
            throw new AssertionError("row " + at + " starts Timer A");
        }
        return start.deferred();
    }

    @Test
    void aTimerNoRowStatesOpensNoTable() {
        Tune tune = Lists.tune("", "", "", 50, Tunes.repeating(List.of(Tunes.row(Map.of(Register.R0, 1))), 0));
        assertTrue(!Csv.write(Tunes.multi(tune)).contains("### timer"),
                Csv.write(Tunes.multi(tune)));
    }

    @Test
    void everyShapeCrossesOver() {
        Source square = Tunes.repeating("square 15", List.of(15, 0), 0);
        Source drum = Tunes.once("drum", List.of(8, 12, 15, 13, 5));
        Map<Register, Integer> all = new java.util.EnumMap<>(Register.class);
        for (Register register : Register.values()) {
            all.put(register, Chip.most(register));
        }
        Tune tune = Lists.tune("a tune", "a composer", "CsvTest", 50, Tunes.repeating(List.of(
                Tunes.row(all),
                new Row(Map.of(), Map.of(
                        Timer.A, Lists.start(Tunes.setting(Register.R8), square, Tunes.retune(Prescaler.BY_4, 122, true, true), false, Map.of()),
                        Timer.D, Lists.start(Tunes.setting(Register.R10), drum, Tunes.retune(Prescaler.BY_200, 0, false, true), false, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(), Map.of(Timer.A, Tunes.bend(Prescaler.BY_4, 118)), Set.of(), Map.of(), Set.of(), Set.of()),
                new Row(Map.of(Register.R8, 12), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()),
                Tunes.EMPTY), 1));
        Multi multi = Tunes.multi(tune);
        assertEquals(multi, Csv.read(Csv.write(multi)));
        assertEquals(multi, Text.read(Text.write(multi)), "and JSON reads it back too");
    }

    @Test
    void aRowThatSetsNoRegisterIsLeftOutOfTheTable() {
        Tune tune = Lists.tune("", "", "", 50, Tunes.repeating(List.of(
                Tunes.row(Map.of(Register.R7, 56)), Tunes.EMPTY,
                Tunes.row(Map.of(Register.R7, 49))), 0));
        String csv = Csv.write(Tunes.multi(tune));
        List<String> rows = csv.lines().dropWhile(one -> !one.startsWith("### registers"))
                .skip(2).takeWhile(one -> !one.isBlank()).toList();
        assertEquals(List.of("0,,,,,,,,56,,,,,,", "2,,,,,,,,49,,,,,,"), rows,
                "the row column is the row number, so a row that sets none is left out");
        assertEquals(Tunes.multi(tune), Csv.read(csv), "and it reads back to three rows");
    }

    @Test
    void aCellWithACommaOrAQuoteInItIsQuoted() {
        Tune tune = Lists.tune("a, \"quoted\", title", "", "", 50, Tunes.repeating(List.of(Tunes.EMPTY), 0));
        String csv = Csv.write(Tunes.multi(tune));
        assertTrue(csv.contains("\"a, \"\"quoted\"\", title\""), csv);
        assertEquals(tune.metadata().title(), Csv.read(csv).tunes().get(0).metadata().title());
    }

    /** A cell cannot have a line feed or a carriage return. The error is one
     *  line, with {@code \n} or {@code \r} in their place (csv.md 5.4). */
    @Test
    void aCellWithALineFeedOrACarriageReturnInItIsOneLine() {
        String line = "a value with a line feed or a carriage return in it, which this form"
                + " cannot write: ";
        for (String[] one : new String[][] {{"a\ntitle", "a\\ntitle"},
                {"a\rtitle", "a\\rtitle"}, {"a\r\ntitle", "a\\r\\ntitle"}}) {
            Tune tune = Lists.tune(one[0], "", "", 50, Tunes.repeating(List.of(Tunes.EMPTY), 0));
            assertEquals(line + one[1], assertThrows(IllegalArgumentException.class,
                    () -> Csv.write(Tunes.multi(tune))).getMessage(), one[1]);
        }
    }

    @Test
    void aTextOfAnotherFormatOrVersionIsTurnedAway() {
        assertEquals("a text of ymxr, and this reads ymxs",
                assertThrows(IllegalArgumentException.class, () -> Csv.read(
                        "### multi\nformat,version,tunes\nymxr,15,1\n")).getMessage());
        assertEquals("version 18, and this reads 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15,"
                + " 16 or 17", assertThrows(IllegalArgumentException.class, () -> Csv.read(
                        "### multi\nformat,version,tunes\nymxs,18,1\n")).getMessage());
    }

    /** Three errors: a file with the name and the columns on one line, as an
     *  old version had them, a file that ends after the name of a block, and
     *  a file with semicolons, also after the first heading. */
    @Test
    void aHeadingThisDoesNotReadIsNamed() {
        IllegalArgumentException old = assertThrows(IllegalArgumentException.class,
                () -> Csv.read("### multi,format,version,tunes\nymxs,4,1\n"));
        assertTrue(String.valueOf(old.getMessage()).contains("has a comma in it"),
                String.valueOf(old.getMessage()));
        IllegalArgumentException alone = assertThrows(IllegalArgumentException.class,
                () -> Csv.read("### multi\n"));
        assertTrue(String.valueOf(alone.getMessage()).contains("names no columns"),
                String.valueOf(alone.getMessage()));
        IllegalArgumentException last = assertThrows(IllegalArgumentException.class,
                () -> Csv.read("### multi\nformat,version,tunes\nymxs,4,1\n\n### tune\n"));
        assertTrue(String.valueOf(last.getMessage()).contains("names no columns"),
                String.valueOf(last.getMessage()));
        for (String semicolons : List.of("### multi\nformat;version;tunes\nymxs;15;1\n",
                "### multi;;\r\nformat;version;tunes\r\nymxs;15;1\r\n")) {
            IllegalArgumentException other = assertThrows(IllegalArgumentException.class,
                    () -> Csv.read(semicolons));
            assertEquals("the separator is \";\", and this reads \",\"", other.getMessage());
        }
    }

    @Test
    void aTextWithNoMultiTableIsTurnedAway() {
        IllegalArgumentException no = assertThrows(IllegalArgumentException.class,
                () -> Csv.read("### tune\ntune\n1\n"));
        assertTrue(String.valueOf(no.getMessage()).contains("multi"),
                String.valueOf(no.getMessage()));
    }

    /** The value block has the columns {@code value1} and up where the rows
     *  have several values, and otherwise only {@code value} (csv.md 3.6). */
    @Test
    void aValueBlockCarriesTheValuesOfItsRow() {
        String csv = """
                ### multi
                format,version,tunes
                ymxs,4,1

                ### tune
                title,composer,writer,rate,rows,repeat
                ,,t,50,2,0

                ### source
                name,repeat
                a sweep,0

                ### value
                row,value1,value2,value3
                0,46,1,15
                1,32,1,13

                ### registers
                row,r7
                0,56

                ### timerA
                row,shape,source,target,prescaler,count,timerReset,placeReset
                0,0,1,17,50,60,1,1
                """;
        Multi read = Csv.read(csv);
        Source source = read.tunes().get(0).sources().get(0);
        assertEquals(3, Tunes.columns(source), "the source is three values a row");
        assertEquals(List.of(List.of(46, 1, 15), List.of(32, 1, 13)),
                source.table().rows(), "the rows read as the cells are");
        String written = Csv.write(read);
        assertTrue(written.contains("row,value1,value2,value3"),
                "the block names the cells it has: " + written);
        assertTrue(written.contains("0,46,1,15"), "and the row is its values: " + written);
        assertEquals(read, Csv.read(written), "the form crosses both ways");
        String three = csv.replace("ymxs,4,1", "ymxs,3,1");
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Csv.read(three)).getMessage());
        assertTrue(said.contains("version 3 has one value a row"), said);
    }

    /** The highest target in a file of version 3 is 13 (json.md 2.4, csv.md
     *  5.1). */
    @Test
    void aFileOfVersion3ReachesTargets0To13() {
        String three = """
                ### multi
                format,version,tunes
                ymxs,3,1

                ### tune
                title,composer,writer,rate,rows,repeat
                ,,t,50,2,0

                ### source
                name,repeat
                a tone,0

                ### value
                row,value
                0,13
                1,0

                ### timerA
                row,shape,source,target,prescaler,count,timerReset,placeReset
                0,0,1,8,50,60,1,1
                """;
        assertEquals(1, Csv.read(three).tunes().size(), "a file of version 3 reads");
        String wide = three.replace("0,0,1,8,", "0,0,1,14,");
        assertEquals("target 14, and version 3 reaches 0 to 13",
                assertThrows(IllegalArgumentException.class, () -> Csv.read(wide))
                        .getMessage());
    }

    @Test
    void aColumnIsFoundByItsNameAndNotItsPlace() {
        String csv = """
                ### multi
                version,tunes,format
                4,1,ymxs

                ### tune
                rows,rate,repeat,writer,composer,title
                1,50,0,a writer,a composer,a title

                ### registers
                r0,row
                200,0
                """;
        Tune tune = Csv.read(csv).tunes().get(0);
        assertEquals("a title", tune.metadata().title());
        assertEquals(50, tune.rate());
        assertEquals(200, Tunes.rows(tune).get(0).registers().get(Register.R0));
    }

    // ----------------------------------------- transformations, version 7

    /** The fade of SPEC.md 3.6.6 in CSV. After the source come V15 to V0 in
     *  the order of their numbers, each a transformation block and an entry
     *  block of 16 rows. The registers come after them. A change of the part
     *  of R8 has only a mapping cell, with the pair {@code r8:k} (csv.md 3.1,
     *  3.9, 6.3). */
    @Test
    void aFadeOfSixteenRemapsCrossesTheForm() {
        Multi fade = Tunes.multi(Fade.tune());
        String csv = Csv.write(fade);
        assertEquals(fade, Csv.read(csv), "the fade reads back");
        assertEquals(csv, Csv.write(Csv.read(csv)), "and writes back as it was");
        List<String> named = csv.lines().filter(one -> one.startsWith("###"))
                .map(one -> one.substring(3).strip()).toList();
        List<String> blocks = new java.util.ArrayList<>(List.of("multi", "tune", "source",
                "value"));
        for (int n = 15; n >= 0; n--) {
            blocks.add("transformation");
            blocks.add("entry");
        }
        blocks.addAll(List.of("registers", "timerA"));
        assertEquals(blocks, named);
        List<String> first = csv.lines().dropWhile(one -> !one.equals("### transformation"))
                .takeWhile(one -> !one.isBlank()).toList();
        assertEquals(List.of("### transformation", "name", "V15"), first);
        List<String> entries = csv.lines().dropWhile(one -> !one.equals("### entry"))
                .takeWhile(one -> !one.isBlank()).toList();
        assertEquals(2 + Fade.VOLUMES, entries.size(), "a row line a key");
        assertEquals("key,entry", entries.get(1));
        assertEquals("0,0", entries.get(2));
        assertEquals("15,15", entries.get(17), "V15 writes each key as it is");
        List<String> rows = csv.lines().dropWhile(one -> !one.startsWith("### timerA"))
                .skip(1).takeWhile(one -> !one.isBlank()).toList();
        assertEquals("row,source,target,prescaler,count,timerReset,placeReset,deferred,"
                + "mapping,first,last,stop", rows.get(0));
        assertEquals("0,1,17,200,192,1,1,,,0,0,", rows.get(1));
        assertEquals("1,,,,,,,,r8:1,,,", rows.get(2));
        assertEquals("16,,,,,,,,r8:16,,,", rows.get(17));
        assertEquals("22,,,,,,,,,,,1", rows.get(18));
        assertEquals(19, rows.size());
        assertEquals(fade, Text.read(Text.write(Csv.read(csv))), "and crosses to JSON");
    }

    /** 256 rows of an entry block, where entry k is k / 2. */
    private static String half() {
        StringBuilder out = new StringBuilder();
        for (int key = 0; key < 256; key++) {
            out.append(key).append(',').append(key / 2).append('\n');
        }
        return out.toString();
    }

    /** A tune of version 7 with a start on setR8 with transformation 1, and a
     *  remap to the identity. */
    private static final String SEVEN = """
            ### multi
            format,version,tunes
            ymxs,7,1

            ### tune
            title,composer,writer,rate,rows,repeat
            ,,t,50,2,0

            ### source
            name,repeat
            square,0

            ### value
            row,value
            0,13
            1,0

            ### transformation
            name
            half

            ### entry
            key,entry
            HALF
            ### registers
            row,r7
            0,56

            ### timerA
            row,shape,target,source,prescaler,count,timerReset,placeReset,deferred,mapping
            0,0,8,1,50,60,1,1,0,1
            1,3,,,,,,,,0
            """.replace("HALF\n", half());

    /** The error of {@code text}. */
    private static String wrong(String text) {
        return String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Csv.read(text)).getMessage());
    }

    @Test
    void aTuneOfVersion7ReadsItsMappings() {
        Tune tune = Csv.read(SEVEN).tunes().get(0);
        YMXS.Transformation half = tune.transformations().get(0);
        assertEquals("half", half.name());
        assertEquals(64, half.entries().get(128));
        assertEquals(Map.of(Register.R8, 1), start(tune, 0).change().mapping());
        assertEquals(Tunes.remap(Map.of(Register.R8, Tunes.IDENTITY)),
                Tunes.rows(tune).get(1).operations().get(Timer.A));
        assertEquals(Csv.read(SEVEN), Csv.read(SEVEN.replace("1,3,,,,,,,,0", "1,3,,,,,,,, 0 ")),
                "white space around the one number is removed");
        assertEquals(Csv.read(SEVEN), Csv.read(SEVEN.replace("0,0,8,1,50,60,1,1,0,1",
                "0,0,8,1,50,60,1,1,0,+1")), "a part is a whole number of 1.7");
        String split = SEVEN.replace("### entry\nkey,entry\n", "### entry\nkey,entry\n")
                .replace("127,63\n", "127,63\n\n### entry\nkey,entry\n");
        assertEquals(Csv.read(SEVEN), Csv.read(split),
                "the entries of two entry blocks continue in file order");
        assertEquals(Text.read(Text.write(Csv.read(SEVEN))), Csv.read(SEVEN),
                "and the tune crosses to JSON");
    }

    /** The errors of csv.md 5.1 that came with version 7, in the order of
     *  csv.md 4.1 steps 5 and 6. */
    @Test
    void eachErrorOfATransformationOrAMappingIsItsLine() {
        assertEquals("tune 1 opens a transformation with 2 rows, and one row opens it",
                wrong(SEVEN.replace("name\nhalf\n", "name\nhalf\nquarter\n")));
        assertEquals("tune 1 opens entries before any transformation",
                wrong(SEVEN.replace("### transformation\nname\nhalf\n\n", "")));
        assertEquals("entry is \"x\", and this form requires a whole number",
                wrong(SEVEN.replace("\n3,1\n", "\n3,x\n")));
        assertEquals("entry is \"\", and this form requires a whole number",
                wrong(SEVEN.replace("key,entry", "key,value")),
                "an entry column absent is the line at the first row line");
        assertEquals("mapping is \"\", and this form requires a whole number a part",
                wrong(SEVEN.replace(",deferred,mapping", ",deferred")),
                "a mapping column absent is an empty cell");
        assertEquals("mapping is \"1 x\", and this form requires a whole number a part",
                wrong(SEVEN.replace("1,1,0,1\n", "1,1,0,1 x\n")));
        assertEquals("mapping is \" \", and this form requires a whole number a part",
                wrong(SEVEN.replace("1,3,,,,,,,,0", "1,3,,,,,,,, ")));
        assertEquals("mapping is \"1.5\", and this form requires a whole number a part",
                wrong(SEVEN.replace("1,1,0,1\n", "1,1,0,1.5\n")));
        assertEquals("mapping is \" 0  0 \", and a mapping of the identity in every part"
                + " is 0", wrong(SEVEN.replace("1,1,0,1\n", "1,1,0, 0  0 \n")));
        assertEquals("row 0 maps through transformation 2, and the tune has 1",
                wrong(SEVEN.replace("1,1,0,1\n", "1,1,0,0 2 -1\n")));
        assertEquals("row 0 maps through transformation -1, and the tune has 1",
                wrong(SEVEN.replace("1,1,0,1\n", "1,1,0,0 -1 2\n")),
                "the numbers are read in order");
        assertEquals("true or false is \"x\", and this form requires a whole number",
                wrong(SEVEN.replace("1,1,0,1\n", "1,1,x,x\n")),
                "a start reads deferred before mapping");
        assertEquals("row 1 sets shape 4 of an effect, and a shape is 0, 1, 2 or 3",
                wrong(SEVEN.replace("1,3,,,,,,,,0", "1,4,,,,,,,,0")));
        assertEquals("tune 1: transformation 1, half: the transformation has 257 entries, and a"
                + " transformation has 1 to 256",
                wrong(SEVEN.replace("\n255,127\n", "\n255,127\n256,128\n")),
                "an error of a transformation is an error of the structure");
        assertEquals("tune 1: transformation 1, half: the transformation has 0 entries, and a"
                + " transformation has 1 to 256",
                wrong(SEVEN.replace("### entry\nkey,entry\n" + half(), "")),
                "a transformation block without an entry block has 0 entries");
        assertEquals(255, Csv.read(SEVEN.replace("\n255,127\n", "\n"))
                .tunes().get(0).transformations().get(0).entries().size(), "255 entries is a transformation");
    }

    /** With a table of 16 entries the source value 16 is past the last key,
     *  15, which is an error of the structure (SPEC.md 3.6.5, csv.md 3.12).
     */
    @Test
    void aKeyAboveTheLastKeyOfATableOf16EntriesIsAnErrorOfTheStructure() {
        StringBuilder sixteen = new StringBuilder();
        for (int key = 0; key < 16; key++) {
            sixteen.append(key).append(',').append(key / 2).append('\n');
        }
        String short16 = SEVEN.replace(half(), sixteen.toString());
        assertEquals(16, Csv.read(short16).tunes().get(0).transformations().get(0)
                .entries().size(), "13 and 0 are keys of 0 to 15");
        assertEquals("tune 1: row 0: Timer A: a source on setR8 whose row 0 is 16, and a key"
                + " is 0 to 15", wrong(short16.replace("\n0,13\n", "\n0,16\n")));
    }

    /** A transformation that no row uses is an error of the form, reported
     *  after a source that no row starts (csv.md 4.1 step 8, 5.1). */
    @Test
    void anUnusedTransformationIsAnErrorAfterTheUnstartedSources() {
        String unused = SEVEN.replace("### registers", """
                ### transformation
                name
                spare

                ### registers""");
        assertEquals("transformation 2, spare, is used by no row, and a transformation a"
                + " tune does not map through is dropped where this form is read",
                wrong(unused));
        String both = unused.replace("### transformation\nname\nhalf", """
                ### source
                name,repeat
                rest,

                ### transformation
                name
                half""");
        assertEquals("source 2, rest, is started by no row, and a source a tune does not run"
                + " is dropped where this form is read\n"
                + "transformation 2, spare, is used by no row, and a transformation a tune"
                + " does not map through is dropped where this form is read", wrong(both));
    }

    /**
     * A carriage return in a name is written as {@code \r}, so that a message
     * is always one line (csv.md 5.1, 5.3). A name in CSV cannot have a line
     * feed, which ends the line (csv.md 2.6). CheckTest has that case.
     */
    @Test
    void aNameWithACarriageReturnIsOneLine() {
        String named = SEVEN.replace("name\nhalf\n", "name\na\rb\n");
        assertEquals("a\rb", Csv.read(named).tunes().get(0).transformations().get(0)
                .name(), "the name read has the character itself");
        assertEquals("tune 1: transformation 1, a\\rb: the transformation has 0 entries, and a"
                + " transformation has 1 to 256",
                wrong(named.replace("### entry\nkey,entry\n" + half(), "")));
        assertEquals("source 2, a\\rb, is started by no row, and a source a tune does not run"
                + " is dropped where this form is read",
                wrong(SEVEN.replace("### transformation\nname\nhalf", """
                        ### source
                        name,repeat
                        a\rb,

                        ### transformation
                        name
                        half""")));
        assertEquals("transformation 2, a\\rb, is used by no row, and a transformation a tune"
                + " does not map through is dropped where this form is read",
                wrong(SEVEN.replace("### registers", """
                        ### transformation
                        name
                        a\rb

                        ### registers""")));
        assertEquals("source a\\rb has rows of 1 and of 2 values, and a source has one shape",
                wrong(SEVEN.replace("name,repeat\nsquare,0\n", "name,repeat\na\rb,0\n")
                        .replace("row,value\n0,13\n1,0\n", "row,value,value2\n0,13,\n1,0,1\n")));
    }

    /** A source with two values a row on a target that needs one is an error
     *  of the form up to version 12, reported when the start is read. In the
     *  current version it is an error of the structure (SPEC.md 1.11, csv.md
     *  5.1). */
    @Test
    void aSourceOfAnotherWidthThanItsTargetIsAnError() {
        assertEquals("a source of 2 values a row on setR8, which reads 1",
                wrong(SEVEN.replace("row,value\n0,13\n1,0\n",
                        "row,value1,value2\n0,13,1\n1,0,1\n")));
        assertEquals("tune 1: row 0: Timer A: a source of 2 values a row on setR8, which"
                + " reads 1", wrong(THIRTEEN.replace("row,value\n0,13\n1,0\n",
                        "row,value1,value2\n0,13,1\n1,0,1\n")));
    }

    /** The transformation of {@link #SEVEN}, in its two blocks. */
    private static final String BLOCKS = "### transformation\nname\nhalf\n\n### entry\n"
            + "key,entry\n" + half();

    /** In a file of version 6 the mapping cells are skipped, and every start
     *  has the identity for every register of its target. Shape 3 is an error
     *  of the form (csv.md 3.10). */
    @Test
    void aFileOfVersion6ReadsAsBefore() {
        String six = SEVEN.replace("ymxs,7,1", "ymxs,6,1").replace("1,3,,,,,,,,0\n", "")
                .replace(BLOCKS, "");
        Tune tune = Csv.read(six).tunes().get(0);
        assertEquals(Map.of(Register.R8, Tunes.IDENTITY), start(tune, 0).change().mapping());
        assertEquals(List.of(), tune.transformations());
        assertEquals(Csv.read(six), Csv.read(six.replace("1,1,0,1\n", "1,1,0,x\n")),
                "a malformed mapping cell is skipped");
        assertEquals(Csv.read(six), Csv.read(six.replace(",deferred,mapping\n",
                ",deferred\n").replace("1,1,0,1\n", "1,1,0\n")), "and so is the column");
        assertEquals("row 1 sets shape 3 of an effect, and a shape is 0, 1 or 2",
                wrong(six + "1,3,,,,,,,,0\n"));
        assertEquals("row 1 sets shape 4 of an effect, and a shape is 0, 1 or 2",
                wrong(six + "1,4,,,,,,,,0\n"));
    }

    /** In a file of version 6 a transformation or an entry block is an
     *  unknown block. The error is the same as that of release 0.6.0 (csv.md
     *  3.10, 4.1 step 5, 5.1). */
    @Test
    void aTransformationOrAnEntryBlockIsAnErrorOfAFileOfVersion6() {
        String six = SEVEN.replace("ymxs,7,1", "ymxs,6,1").replace("1,3,,,,,,,,0\n", "");
        assertTrue(six.contains(BLOCKS), six);
        assertEquals("tune 1 opens a \"### transformation\" table, which this form does not"
                + " have", wrong(six));
        assertEquals("tune 1 opens a \"### entry\" table, which this form does not have",
                wrong(six.replace(BLOCKS, "### entry\nkey,entry\n0,x\n\n")),
                "an entry block is the error before its cells are read");
        assertEquals("tune 1 opens a \"### entry\" table, which this form does not have",
                wrong(six.replace(BLOCKS, "### entry\nkey,entry\n0,0\n\n"
                        + "### transformation\nname\nhalf\n\n")),
                "the first in file order is the error");
        assertEquals("tune 1 opens a \"### transformation\" table, which this form does not"
                + " have", wrong(six.replace("ymxs,6,1", "ymxs,5,1")),
                "and in a file of version 5");
    }

    /** A transformation whose name has a line feed cannot be written (csv.md
     *  5.4). */
    @Test
    void aTransformationNameWithALineFeedInItIsAnError() {
        YMXS.Transformation two = new YMXS.Transformation("two\nlines",
                Fade.volumes(5).entries());
        Tune tune = Lists.tune("", "", "t", 50, Tunes.repeating(List.of(new Row(Map.of(),
                Map.of(Timer.A, Fade.voice(Fade.NOTE, Lists.through(Register.R8, two))),
                Set.of(), Map.of(), Set.of(), Set.of())), 0));
        assertEquals("a value with a line feed or a carriage return in it, which this form"
                + " cannot write: two\\nlines", assertThrows(IllegalArgumentException.class,
                        () -> Csv.write(Tunes.multi(tune))).getMessage());
    }

    /** A transformation with an empty name is the row {@code ""}, since a
     *  reader skips an empty line. It reads back as it was (csv.md 2.5, 6.4).
     */
    @Test
    void aTransformationOfTheEmptyNameCrossesBack() {
        Multi nameless = Csv.read(SEVEN.replace("name\nhalf\n", "name\n\"\"\n"));
        assertEquals("", nameless.tunes().get(0).transformations().get(0).name());
        String written = Csv.write(nameless);
        assertTrue(written.contains("### transformation\nname\n\"\"\n"), written);
        assertEquals(nameless, Csv.read(written));
        assertEquals(written, Csv.write(Csv.read(written)), "and is written again as it was");
    }

    /** White space is as Unicode defines it, and a number has only the digits
     *  0 to 9 (csv.md 1.3, 1.7). */
    @Test
    void whiteSpaceIsThePropertyWhiteSpaceAndADigitIs0To9() {
        Multi seven = Csv.read(SEVEN);
        for (String white : List.of("\u00a0", "\u0085", "\u2007", "\u202f", "\u3000")) {
            assertEquals(seven, Csv.read(SEVEN.replace("0,13\n", "0,13" + white + "\n")
                    .replace("### source", "### source" + white)
                    .replace("\n\n### value", "\n" + white + "\n### value")),
                    "U+" + Integer.toHexString(white.charAt(0)) + " is white space");
        }
        assertEquals("row 0: Timer A: a mapping of 2 parts on setR8, which reads 1",
                wrong(SEVEN.replace("1,1,0,1\n", "1,1,0,1\u00a01\n")),
                "U+00A0 splits a mapping cell");
        assertEquals("value is \"13\u001c\", and this form requires a whole number",
                wrong(SEVEN.replace("0,13\n", "0,13\u001c\n")),
                "U+001C is outside White_Space");
        assertEquals("value is \"\u0661\u0663\", and this form requires a whole number",
                wrong(SEVEN.replace("0,13\n", "0,\u0661\u0663\n")));
        assertEquals("mapping is \"\uff11\", and this form requires a whole number a part",
                wrong(SEVEN.replace("1,1,0,1\n", "1,1,0,\uff11\n")));
        String named = Csv.write(Csv.read(SEVEN.replace("square,0", "\u00a0square,0")));
        assertTrue(named.contains("\n\"\u00a0square\",0\n"), "a name that opens with white"
                + " space is quoted: " + named);
        assertTrue(Csv.write(Csv.read(SEVEN.replace("square,0", "\u001csquare,0")))
                .contains("\n\u001csquare,0\n"), "and one that opens with U+001C is not");
    }

    /** The start on Timer A in row {@code at}. */
    private static Start start(Tune tune, int at) {
        if (!(tune.table().rows().get(at).operations().get(Timer.A) instanceof Start start)) {
            throw new AssertionError("row " + at + " starts Timer A");
        }
        return start;
    }

    /** Copy from frame is source 0 of a start. A file before version 9 cannot
     *  have it (csv.md 3.9, 3.10, 5.1). */
    @Test
    void copyFromFrameIsSource0() {
        String csv = Csv.write(Tunes.multi(TextTest.copies()));
        List<String> rows = csv.lines().dropWhile(one -> !one.startsWith("### timerA"))
                .skip(2).takeWhile(one -> !one.isBlank()).toList();
        assertEquals("0,0,18,4,100,1,1,,r2:0 r3:0 r9:1,0,0,", rows.get(0), csv);
        assertEquals(Tunes.multi(TextTest.copies()), Csv.read(csv), "the form reads back");
        assertEquals(Tunes.multi(TextTest.copies()), Text.read(Text.write(Csv.read(csv))),
                "and crosses to JSON");
        String nine = csv.replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,9,1").replace("""
                ### timerA
                row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
                0,0,18,4,100,1,1,,r2:0 r3:0 r9:1,0,0,
                2,,,,,,,,,,,1
                """, """
                ### timerA
                row,shape,target,source,prescaler,count,timerReset,placeReset,deferred,mapping,first,last
                0,0,18,0,4,100,1,1,0,0 0 1,0,0
                2,2,,,,,,,,,,
                """).replace("""
                ### timerB
                row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
                0,1,10,4,150,1,1,,r10:0,0,1,
                2,,,,,,,,,,,1
                """, """
                ### timerB
                row,shape,target,source,prescaler,count,timerReset,placeReset,deferred,mapping,first,last
                0,0,10,1,4,150,1,1,0,0,0,1
                2,2,,,,,,,,,,
                """);
        assertEquals(Tunes.multi(TextTest.copies()), Csv.read(nine),
                "a file of version 9 reads into the same structure");
        String eight = nine.replace("ymxs,9,1", "ymxs,8,1");
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Csv.read(eight)).getMessage());
        assertEquals("row 0 starts source 0, and the tune runs 1", said);
    }

    /** The cut of a start or a change is in the cells {@code first} and
     *  {@code last}, which are empty where the row leaves the cut as it is
     *  (csv.md 3.9). */
    @Test
    void aCutAndARecutCrossTheForm() {
        String csv = Csv.write(Tunes.multi(TextTest.cuts()));
        List<String> rows = csv.lines().dropWhile(one -> !one.startsWith("### timerA"))
                .skip(2).takeWhile(one -> !one.isBlank()).toList();
        assertEquals(List.of("0,1,8,4,100,1,1,,,1,3,", "1,,,,,,,,,2,5,", "2,,,,,,,,,,,1"),
                rows);
        assertEquals(Tunes.multi(TextTest.cuts()), Csv.read(csv), "the form reads back");
        assertEquals(Tunes.multi(TextTest.cuts()), Text.read(Text.write(Csv.read(csv))),
                "and crosses to JSON");
    }

    /** A file of version 7 has no cuts, so the cells are skipped and every
     *  start plays its whole source. Shape 4 is an error of the form (csv.md
     *  3.10, 5.1). */
    @Test
    void aFileOfVersion7ReadsEveryStartUnderTheWholeTable() throws IOException {
        String seven = Files.readString(Path.of("doc/tunes/example.csv"))
                .replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,7,1")
                .replace("""
                        row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
                        0,1,8,50,60,1,1,,r8:0,0,1,
                        1,,,50,61,,,,,,,
                        3,,,,,,,,,,,1
                        """, """
                        row,shape,target,source,prescaler,count,timerReset,placeReset,deferred,mapping,first,last
                        0,0,8,1,50,60,1,1,0,0,0,1
                        1,1,,,50,61,0,0,,,,
                        3,2,,,,,,,,,,
                        """);
        assertEquals(Csv.read(Files.readString(Path.of("doc/tunes/example.csv"))),
                Csv.read(seven), "the tune of this version with the cut of its whole table");
        Tune tune = Csv.read(seven).tunes().get(0);
        assertEquals(new Cut(0, 1), Tunes.cut(tune, start(tune, 0)),
                "the whole table of square 13");
        String eight = seven.replace("ymxs,7,1", "ymxs,8,1").replace("0,0,8,1,50,60,1,1,0,0,0,1",
                "0,0,8,1,50,60,1,1,0,0,1,1");
        Tune cut = Csv.read(eight).tunes().get(0);
        assertEquals(new Cut(1, 1), Tunes.cut(cut, start(cut, 0)),
                "a file of version 8 reads the cells");
        String four = seven.replace("1,1,,,50,61,0,0,,,,", "1,4,,,,,,,,,0,0");
        String said = String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Csv.read(four)).getMessage());
        assertEquals("row 1 sets shape 4 of an effect, and a shape is 0, 1, 2 or 3", said);
    }

    /** A tune of version 13: row 0 starts a square on R8, row 1 changes the
     *  count, and row 2 stops. */
    private static final String THIRTEEN = """
            ### multi
            format,version,tunes
            ymxs,13,1

            ### tune
            title,composer,writer,rate,rows,repeat
            ,,t,50,3,0

            ### source
            name,repeat
            square,0

            ### value
            row,value
            0,13
            1,0

            ### registers
            row,r7
            0,56

            ### timerA
            row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
            0,1,8,50,60,1,1,,,,,
            1,,,,61,,,,,,,
            2,,,,,,,,,,,1
            """;

    /** In version 13 a line is a start where {@code source} is filled, a stop
     *  where {@code stop} is 1, a change where any other cell is filled, and
     *  otherwise leaves the timer as it is. A column that is not in the file
     *  counts as empty in every line. {@code shape} is an unknown column, and
     *  is skipped (csv.md 3.9, 3.10). */
    @Test
    void aRowLineOfVersion13StartsChangesStopsOrLeavesTheTimer() {
        Multi read = Csv.read(THIRTEEN);
        assertEquals(new YMXS.Change(java.util.Optional.empty(), java.util.OptionalInt.of(61),
                Map.of(), java.util.Optional.empty(), false, false),
                read.tunes().get(0).table().rows().get(1).operations().get(Timer.A));
        assertEquals(read, Text.read(Text.write(read)), "and crosses to JSON");
        assertEquals(read, Csv.read(THIRTEEN.replace("row,source,", "row,shape,source,")
                .replace("0,1,8,", "0,7,1,8,").replace("1,,,,61,", "1,x,,,,61,")
                .replace("2,,,,,,,,,,,1", "2,,,,,,,,,,,,1")), "a reader skips shape");
        assertEquals(read, Csv.read(THIRTEEN.replace(",mapping,first,last,stop", ",stop")
                .replace("0,1,8,50,60,1,1,,,,,", "0,1,8,50,60,1,1,,")
                .replace("1,,,,61,,,,,,,", "1,,,,61,,,,")
                .replace("2,,,,,,,,,,,1", "2,,,,,,,,1")), "absent columns are empty cells");
        Multi left = Csv.read(THIRTEEN.replace("1,,,,61,,,,,,,", "1,,,,,,,,,,,"));
        assertTrue(left.tunes().get(0).table().rows().get(1).operations().isEmpty(),
                "a row line of empty cells leaves the timer");
        assertEquals(Csv.read(THIRTEEN), Csv.read(Csv.write(Csv.read(THIRTEEN))));
        assertTrue(Csv.write(read).contains("0,1,8,50,60,1,1,,,,,\n1,,,,61,,,,,,,\n"
                + "2,,,,,,,,,,,1\n"), Csv.write(read));
    }

    /** The errors of a line in version 13. First each cell is checked, in the
     *  order of csv.md 3.9, and then the line as a whole (csv.md 3.10, 5.1).
     */
    @Test
    void eachErrorOfARowLineOfVersion13IsItsLine() {
        assertEquals("timerA timerReset at row 0 is 0, and timerReset is 1 or empty",
                wrong(THIRTEEN.replace("0,1,8,50,60,1,1,", "0,1,8,50,60,0,1,")));
        assertEquals("timerA deferred at row 0 is -1, and deferred is 1 or empty",
                wrong(THIRTEEN.replace("0,1,8,50,60,1,1,,", "0,1,8,50,60,1,1,-1,")));
        assertEquals("timerA stop at row 2 is 2, and stop is 1 or empty",
                wrong(THIRTEEN.replace("2,,,,,,,,,,,1", "2,,,,,,,,,,,2")));
        assertEquals("row 2 stops Timer A and sets count, and a stop sets no field",
                wrong(THIRTEEN.replace("2,,,,,,,,,,,1", "2,,,,5,,,,,,,1")));
        assertEquals("row 2 stops Timer A and sets placeReset, and a stop sets no field",
                wrong(THIRTEEN.replace("2,,,,,,,,,,,1", "2,,,,,,1,,,,,1")));
        assertEquals("row 1 sets target on Timer A without a source, and target is a field"
                + " of a start", wrong(THIRTEEN.replace("1,,,,61,", "1,,9,,61,")));
        assertEquals("row 1 sets deferred on Timer A without a source, and deferred is a"
                + " field of a start", wrong(THIRTEEN.replace("1,,,,61,,,,,,,",
                        "1,,,,61,,,1,,,,")));
        assertEquals("row 1 sets first on Timer A without last, and a cut is the two"
                + " together", wrong(THIRTEEN.replace("1,,,,61,,,,,,,", "1,,,,61,,,,,0,,")));
        assertEquals("row 1 sets last on Timer A without first, and a cut is the two"
                + " together", wrong(THIRTEEN.replace("1,,,,61,,,,,,,", "1,,,,61,,,,,,1,")));
        assertEquals("tune 1: row 0: Timer A: a start of no target, and this timer keeps none",
                wrong(THIRTEEN.replace("0,1,8,", "0,1,,")),
                "a start of an empty target runs on the target its timer keeps");
        assertEquals("tune 1: row 0: Timer A: a start of source 2, and the tune has 1",
                wrong(THIRTEEN.replace("0,1,8,", "0,2,8,")));
        assertEquals("count is \"x\", and this form requires a whole number",
                wrong(THIRTEEN.replace("1,,,,61,", "1,,,,x,")));
        String pairs = ", and this form requires pairs rN:k";
        for (String cell : List.of(" ", "r8", "r8:", "r8:x", "R8:1", "r14:1", "r08:1", "8:1",
                "r8:1 x", "r8:1:2")) {
            assertEquals("mapping is \"" + cell + "\"" + pairs,
                    wrong(THIRTEEN.replace("1,,,,61,,,,,,,", "1,,,,61,,,,\"" + cell
                            + "\",,,")), cell);
        }
        assertEquals("mapping is \"r8:0 r10:0 r8:0\", and it sets r8 twice",
                wrong(THIRTEEN.replace("1,,,,61,,,,,,,", "1,,,,61,,,,r8:0 r10:0 r8:0,,,")));
        assertEquals("tune 1: row 1: Timer A: a mapping through transformation 1, and the"
                + " tune has 0", wrong(THIRTEEN.replace("1,,,,61,,,,,,,",
                        "1,,,,61,,,,r8:+1,,,")), "a part is a whole number of 1.7");
        assertEquals("tune 1: row 0: Timer A: a start of no count, and this timer keeps none",
                wrong(THIRTEEN.replace("0,1,8,50,60,", "0,1,8,50,,")));
    }

    /** {@code syncA} to {@code syncC} in the registers block are 1 or empty,
     *  and are there for each voice that some row syncs. They are an error of
     *  a file before version 10 (csv.md 3.7, 3.10). */
    @Test
    void aSyncCrossesTheForm() {
        String csv = Csv.write(Tunes.multi(TextTest.syncs()));
        assertTrue(csv.contains("row,r0,r1,r2,r3,r4,r5,r6,r7,r8,r9,r10,r11,r12,r13,syncA,syncB,"
                + "syncC\n0,100,1,,,,,,56,,,,,,,1,,\n2,,,50,,,,,,,,,,,,,1,1\n"), csv);
        assertEquals(Tunes.multi(TextTest.syncs()), Csv.read(csv), "the form reads back");
        assertEquals(Tunes.multi(TextTest.syncs()), Text.read(Text.write(Csv.read(csv))),
                "the two forms read one tune");
        String nine = csv.replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,9,1");
        assertEquals("syncA, and version 9 has no syncs", String.valueOf(assertThrows(
                IllegalArgumentException.class, () -> Csv.read(nine)).getMessage()));
        String two = csv.replace("\n0,100,1,,,,,,56,,,,,,,1,,\n", "\n0,100,1,,,,,,56,,,,,,,2,,\n");
        assertEquals("syncA at row 0 is 2, and a sync is 1 or empty", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Csv.read(two)).getMessage()));
    }

    /** {@code syncStepsA} to {@code syncStepsC} in the registers block come
     *  after the syncs. A cell has the length that the row sets, which can be
     *  1, or is empty. The columns are an error of a file before version 12,
     *  and a length outside 1 to 16 is an error of the structure (csv.md 3.7,
     *  3.10, 5.1). */
    @Test
    void aSyncLengthCrossesTheForm() {
        String csv = Csv.write(Tunes.multi(TextTest.syncSteps()));
        assertTrue(csv.contains("row,r0,r1,r2,r3,r4,r5,r6,r7,r8,r9,r10,r11,r12,r13,syncA,syncB,"
                + "syncC,syncStepsA,syncStepsB,syncStepsC\n0,100,1,,,,,,56,,,,,,,1,,,,,\n"
                + "1,,,,,,,,,,,,,,,,,,2,,\n2,,,50,,,,,,,,,,,,,1,1,,3,8\n"), csv);
        assertEquals(Tunes.multi(TextTest.syncSteps()), Csv.read(csv), "the form reads back");
        assertEquals(Tunes.multi(TextTest.syncSteps()), Text.read(Text.write(Csv.read(csv))),
                "the two forms read one tune");
        String one = csv.replace("\n2,,,50,,,,,,,,,,,,,1,1,,3,8\n",
                "\n2,,,50,,,,,,,,,,,,,1,1,1,1,8\n");
        assertEquals(Map.of(Voice.A, 1, Voice.B, 1, Voice.C, 8), row(one, 2).syncSteps(),
                "a cell of 1 sets a sync length of 1");
        assertEquals(Map.of(), row(csv, 0).syncSteps(), "an empty cell leaves the length");
        assertEquals(one, Csv.write(Csv.read(one)), "a length of 1 is written as 1");
        String eleven = csv.replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,11,1");
        assertEquals("syncStepsA, and version 11 has no sync lengths", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Csv.read(eleven))
                        .getMessage()));
        String x = csv.replace("\n1,,,,,,,,,,,,,,,,,,2,,\n", "\n1,,,,,,,,,,,,,,,,,,x,,\n");
        assertEquals("syncStepsA is \"x\", and this form requires a whole number",
                String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Csv.read(x)).getMessage()));
        String outside = csv.replace("\n1,,,,,,,,,,,,,,,,,,2,,\n", "\n1,,,,,,,,,,,,,,,,,,17,,\n");
        assertEquals("tune 1: row 1: a sync length of 17 for voice A: a sync is 1 to 16 steps",
                String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Csv.read(outside)).getMessage()));
    }

    /** The targets 28 to 30 are an error of a file before version 13, where
     *  the highest one is 27 (csv.md 3.9, 3.10, 5.1). */
    @Test
    void aSyncVoiceTargetCrossesTheForm() {
        String csv = Csv.write(Tunes.multi(TextTest.syncVoice()));
        assertTrue(csv.contains("\n0,1,28,4,100,1,1,,,0,1,\n"), csv);
        assertTrue(csv.contains(",r13,syncStepsA\n0,,,,,,,,62,,,,,,,4\n2,,,,,,,,,,,,,,,1\n"),
                csv);
        assertEquals(Tunes.multi(TextTest.syncVoice()), Csv.read(csv), "the form reads back");
        assertEquals(Tunes.multi(TextTest.syncVoice()), Text.read(Text.write(Csv.read(csv))),
                "the two forms read one tune");
        assertEquals("target 31, and version 15 reaches 0 to 30",
                wrong(csv.replace("\n0,1,28,", "\n0,1,31,")));
        String twelve = Csv.write(Tunes.multi(TextTest.syncs()))
                .replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,12,1")
                .replace("""
                        row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
                        1,0,25,4,100,1,1,,r0:0 r1:0,0,0,
                        """, """
                        row,shape,target,source,prescaler,count,timerReset,placeReset,deferred,mapping,first,last
                        1,0,25,0,4,100,1,1,0,0,0,0
                        """);
        assertEquals(Text.read(Text.write(Tunes.multi(TextTest.syncs()))), Csv.read(twelve),
                "a target of 25 in a file of version 12");
        assertEquals("target 28, and version 12 reaches 0 to 27",
                wrong(twelve.replace("\n1,0,25,", "\n1,0,28,")));
        assertEquals("target 30, and version 10 reaches 0 to 27",
                wrong(twelve.replace("ymxs,12,1", "ymxs,10,1").replace("\n1,0,25,",
                        "\n1,0,30,")));
    }

    /** Row {@code at} of the first tune in the file. */
    private static Row row(String csv, int at) {
        return Csv.read(csv).tunes().get(0).table().rows().get(at);
    }

    /** A file of version 12 has the sync length of every voice in every row,
     *  and an empty cell is 1. The tune has only the lengths that change:
     *  where a row differs from the row before, and before row 0 the length
     *  is 1, and where the repeat row differs from the last row (csv.md 3.8,
     *  json.md 5.5). */
    @Test
    void aSyncLengthOfVersionTwelveReadsAsTheLengthsTheRowsSet() {
        String twelve = """
                ### multi
                format,version,tunes
                ymxs,12,1

                ### tune
                title,composer,writer,rate,rows,repeat
                t,,TextTest,50,4,1

                ### registers
                row,r7,syncStepsA,syncStepsC
                0,56,2,
                1,,2,1
                2,,2,
                3,,3,5
                """;
        assertEquals(Tunes.multi(TextTest.twelveSteps()), Csv.read(twelve));
        assertEquals(Text.read(TextTest.TWELVE_STEPS), Csv.read(twelve), "the two forms");
    }

    /** A file of version 11 has {@code evenSyncA} to {@code evenSyncC}, 1 or
     *  empty. A 1 is a sync length of 2 in that row. In another version these
     *  columns are an error of the form (csv.md 3.10, 5.1). */
    @Test
    void anEvenSyncOfVersionElevenReadsAsTwoSteps() {
        String csv = Csv.write(Tunes.multi(TextTest.syncSteps()))
                .replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,11,1")
                .replace("""
                        row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,stop
                        1,0,25,4,100,1,1,,r0:0 r1:0,0,0,
                        """, """
                        row,shape,target,source,prescaler,count,timerReset,placeReset,deferred,mapping,first,last
                        1,0,25,0,4,100,1,1,0,0,0,0
                        """)
                .replace("syncStepsA,syncStepsB,syncStepsC", "evenSyncA,evenSyncB,evenSyncC")
                .replace("\n1,,,,,,,,,,,,,,,,,,2,,\n", "\n1,,,,,,,,,,,,,,,,,,1,,\n")
                .replace("\n2,,,50,,,,,,,,,,,,,1,1,,3,8\n", "\n2,,,50,,,,,,,,,,,,,1,1,,1,\n");
        assertEquals(Map.of(Voice.A, 2), row(csv, 1).syncSteps(), "an even sync is 2 steps");
        assertEquals(Map.of(Voice.A, 1, Voice.B, 2), row(csv, 2).syncSteps(),
                "an even sync is 2 steps, and voice A is back at 1");
        assertEquals(Map.of(Voice.B, 1), row(csv, 0).syncSteps(),
                "the repeat row sets voice B back to 1");
        String twelve = csv.replace("ymxs,11,1", "ymxs," + Json.VERSION + ",1");
        assertEquals("evenSyncA, and version " + Json.VERSION + " has no even syncs",
                String.valueOf(assertThrows(IllegalArgumentException.class,
                        () -> Csv.read(twelve)).getMessage()));
        String ten = csv.replace("ymxs,11,1", "ymxs,10,1");
        assertEquals("evenSyncA, and version 10 has no even syncs", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Csv.read(ten)).getMessage()));
        String two = csv.replace("\n1,,,,,,,,,,,,,,,,,,1,,\n", "\n1,,,,,,,,,,,,,,,,,,2,,\n");
        assertEquals("evenSyncA at row 1 is 2, and an even sync is 1 or empty", String.valueOf(
                assertThrows(IllegalArgumentException.class, () -> Csv.read(two)).getMessage()));
    }

    /** {@code claimRestore} is 1 where a row claims the timer, 2 where it
     *  restores it, and 3 for both. It comes after {@code stop}, and is
     *  written only in the block of a timer that some row claims or restores.
     *  A timer without operations has a block for these lines too. Where a
     *  row has two lines the last one counts, also for the claim and the
     *  restore (csv.md 3.9, 3.10). */
    @Test
    void aClaimAndARestoreCrossTheForm() {
        Multi claims = Tunes.multi(TextTest.claims());
        String csv = Csv.write(claims);
        String columns = "row,source,target,prescaler,count,timerReset,placeReset,deferred,"
                + "mapping,first,last,stop,claimRestore\n";
        assertTrue(csv.contains("### timerA\n" + columns + "0,1,8,50,60,1,1,,,,,,1\n"
                + "1,,,,61,,,,,,,,\n2,,,,,,,,,,,1,2\n"), csv);
        assertTrue(csv.contains("### timerD\n" + columns + "1,,,,,,,,,,,,3\n"), csv);
        assertEquals(claims, Csv.read(csv), "the form reads back");
        assertEquals(claims, Text.read(Text.write(Csv.read(csv))), "the two forms read one tune");
        assertFalse(Csv.write(Csv.read(THIRTEEN)).contains("claim"),
                "a timer that no row claims or restores has no claimRestore column");
        assertEquals(later(), Csv.read(csv.replace("1,,,,,,,,,,,,3\n",
                "1,,,,,,,,,,,,3\n1,,,,,,,,,,,,\n")), "the later row line of row 1");
        assertEquals("timerA claimRestore, and version 13 has no claims", wrong(csv.replace(
                "ymxs," + Json.ONE_COLUMN + ",1", "ymxs,13,1")));
        assertEquals("timerA claimRestore, and version 14 has claim and restore",
                wrong(csv.replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,14,1")));
        for (String cell : List.of("0", "4", "-1", " 1", "+1")) {
            assertEquals("timerA claimRestore at row 0 is " + cell + ", and claimRestore is 1,"
                    + " 2, 3 or empty", wrong(csv.replace("0,1,8,50,60,1,1,,,,,,1\n",
                    "0,1,8,50,60,1,1,,,,,," + cell + "\n")));
        }
    }

    /** The tune of {@link TextTest#claims}, where row 1 leaves Timer D as it
     *  is. */
    private static Multi later() {
        Tune tune = TextTest.claims();
        List<Row> rows = tune.table().rows();
        return Tunes.multi(Lists.withRows(tune, List.of(rows.get(0),
                TextTest.claiming(rows.get(1), Set.of(), Set.of()), rows.get(2))));
    }

    /** A file of version 14 has two columns, {@code claim} and
     *  {@code restore}, with a 1 where a row does so. It reads as the same
     *  tune as in version 15. In versions 13 and 15 these columns are an
     *  error of the form (csv.md 3.9, 3.10). */
    @Test
    void aFileOfVersion14HasTheClaimsAndTheRestoresInTwoCells() {
        Multi claims = Tunes.multi(TextTest.claims());
        String csv = Csv.write(claims).replace("ymxs," + Json.ONE_COLUMN + ",1", "ymxs,14,1")
                .replace("stop,claimRestore\n", "stop,claim,restore\n")
                .replace("0,1,8,50,60,1,1,,,,,,1\n", "0,1,8,50,60,1,1,,,,,,1,\n")
                .replace("2,,,,,,,,,,,1,2\n", "2,,,,,,,,,,,1,,1\n")
                .replace("1,,,,,,,,,,,,3\n", "1,,,,,,,,,,,,1,1\n");
        assertEquals(claims, Csv.read(csv));
        assertEquals(Csv.write(claims), Csv.write(Csv.read(csv)));
        assertEquals(later(), Csv.read(csv.replace("1,,,,,,,,,,,,1,1\n",
                "1,,,,,,,,,,,,1,1\n1,,,,,,,,,,,,,\n")), "the later row line of row 1");
        assertEquals("timerA claim at row 0 is 2, and claim is 1 or empty", wrong(csv.replace(
                "0,1,8,50,60,1,1,,,,,,1,\n", "0,1,8,50,60,1,1,,,,,,2,\n")));
        assertEquals("timerA claim, and version 13 has no claims", wrong(csv.replace(
                "ymxs,14,1", "ymxs,13,1")));
        String fifteen = csv.replace("ymxs,14,1", "ymxs,15,1");
        assertEquals("timerA claim, and version 15 has claimRestore", wrong(fifteen));
        assertEquals("timerA restore, and version 15 has claimRestore", wrong(fifteen
                .replace("stop,claim,restore\n", "stop,other,restore\n")));
        assertEquals("timerA claim, and version 16 has claimRestore", wrong(csv.replace(
                "ymxs,14,1", "ymxs,16,1")));
    }

    /** doc/tunes/example.json with an author, and with comments of four
     *  lines: a line, an empty line, a line that begins with spaces and has a
     *  comma, and an empty last line. */
    private static Multi credited(String comments) throws IOException {
        Tune tune = Text.read(Files.readString(Path.of("doc/tunes/example.json")))
                .tunes().get(0);
        return new Multi(List.of(new Tune(new Metadata(tune.metadata().title(),
                tune.metadata().composer(), tune.metadata().writer(), "Steen", comments),
                tune.rate(), tune.sources(), tune.transformations(), tune.table())));
    }

    /** The author is in a column after {@code repeat}, and the comments are
     *  in a block after the tune block, with one row for each line. Both read
     *  back as they were, in JSON and in CSV (csv.md 3.4, json.md 3.1). */
    @Test
    void anAuthorIsAColumnAndCommentsARowALine() throws IOException {
        Multi multi = credited("one\n\n  two, three\n");
        String said = Csv.write(multi);
        assertTrue(said.contains("title,composer,writer,rate,rows,repeat,author\n"
                + "\"Four rows, one square\",,by hand,50,4,0,Steen\n"), said);
        assertTrue(said.contains("### comments\nrow,line\n0,one\n1,\n2,\"  two, three\"\n3,\n"),
                said);
        assertEquals(multi, Csv.read(said), "the CSV reads back as written");
        String json = Text.write(multi);
        assertTrue(json.contains("\"title\": \"Four rows, one square\",\n"
                + "      \"author\": \"Steen\",\n      \"composer\": \"\",\n"
                + "      \"writer\": \"by hand\",\n"
                + "      \"comments\": \"one\\n\\n  two, three\\n\",\n"), json);
        assertEquals(multi, Text.read(json), "the JSON reads back as written");
    }

    /** The comments are the same after a spreadsheet has saved the file, also
     *  an empty line and a line that begins with ### (csv.md 3.4). */
    @Test
    void aSpreadsheetKeepsEachLineOfTheComments() throws IOException {
        Multi multi = credited("one\n\n### two\n");
        assertEquals(multi, Csv.read(saved(Csv.write(multi))));
    }

    /** A carriage return in the comments is an error, as it is in a title
     *  (csv.md 5.4). A reader would drop it at the end of a line. */
    @Test
    void aCarriageReturnInTheCommentsIsAnError() throws IOException {
        Multi multi = credited("one\r\ntwo");
        assertTrue(String.valueOf(assertThrows(IllegalArgumentException.class,
                () -> Csv.write(multi)).getMessage())
                .startsWith("a value with a line feed or a carriage return"));
    }

    // -------------------- scales, detunes and pitch targets, version 16

    /** The tables of {@link TextTest#pitches}. */
    private static final String SIXTEEN = """
            ### multi
            format,version,tunes
            ymxs,16,1

            ### tune
            title,composer,writer,rate,rows,repeat
            pitches,,t,50,8,0

            ### source
            name,repeat
            triangle,0

            ### value
            row,value
            0,0
            1,1
            2,2
            3,1

            ### source
            name,repeat
            buzzer,0

            ### value
            row,value1,value2
            0,0,8
            1,1,8
            2,2,8

            ### scale
            target,period,octave
            tone,268369920,512
            buzzer,2147483647,16384

            ### detune
            name
            flat

            ### step
            level,step
            0,0
            1,0
            2,0

            ### detune
            name
            "down, up"

            ### step
            level,step
            0,-12
            1,0
            2,12

            ### detune
            name
            ""

            ### step
            level,step
            0,-16383
            1,-1
            2,0

            ### registers
            row,r0,r1,r2,r3,r4,r5,r6,r7,r8,r9,r10,r11,r12,r13
            0,,,,,,,,56,,,,,,

            ### timerA
            row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
            0,1,31,4,100,1,1,,,,,700,1,
            3,,,,90,,,,,,,712,,
            4,,,,,,1,,,,,,2,
            5,,,,,,,,,1,3,16383,3,
            7,,,,,,,,,,,,,1

            ### timerB
            row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
            1,1,32,10,0,,,,,,,0,1,
            2,,,,,,1,,,,,,,
            4,1,,,,,,,,,,24,,
            5,1,,,,,,,,,,,2,
            6,1,,,,,,,,,,,,

            ### timerC
            row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
            0,,,,255,,,,,,,900,,
            2,1,33,200,,,,,,,,,2,
            4,,,,,1,1,,,1,3,901,,

            ### timerD
            row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
            0,2,34,50,60,1,1,,,,,5000,2,
            3,,,,61,,,,,,,5100,,
            7,,,,,,,,,,,,,1
            """;

    /** The scales of a tune are in one block after the transformations. A
     *  detune is a {@code detune} block and a {@code step} block after it.
     *  {@code note} and {@code detune} are columns of a timer, between
     *  {@code last} and {@code stop} (csv.md 3.1, 3.9, 3.13 to 3.15). */
    @Test
    void scalesDetunesAndPitchTargetsCrossTheTables() {
        Multi multi = Tunes.multi(TextTest.pitches());
        assertEquals(SIXTEEN, Csv.write(multi));
        assertEquals(multi, Csv.read(SIXTEEN), "the tables read back");
        String json = Text.write(multi);
        assertEquals(json, Text.write(Csv.read(Csv.write(Text.read(json)))),
                "JSON to CSV and back is the same text");
        assertEquals(multi, Csv.read(saved(SIXTEEN)), "a spreadsheet has saved the file");
    }

    /** A timer has the column {@code note} where a row sets a note, and the
     *  column {@code detune} where a row sets a detune. Each is alone in the
     *  block of the other timer here, and {@code claimRestore} is after
     *  {@code stop} (csv.md 3.9, 6.2). */
    @Test
    void aNoteOrADetuneIsAColumnWhereARowSetsIt() {
        Tune tune = TextTest.pitches();
        Row row = tune.table().rows().get(1);
        Tune one = new Tune(new Metadata("", "", ""), 50, tune.sources(), List.of(),
                Tunes.repeating(List.of(
                new Row(Map.of(), Map.of(
                        Timer.A, Tunes.starting(1, Tunes.target(31), Prescaler.BY_4, 0, true,
                                true, false, Map.of(), new Cut(0, 1)),
                        Timer.B, new Change(Optional.empty(), OptionalInt.of(9), Map.of(),
                                Optional.empty(), OptionalInt.of(5), OptionalInt.empty(), false,
                                false),
                        Timer.C, new Change(Optional.empty(), OptionalInt.of(9), Map.of(),
                                Optional.empty(), OptionalInt.empty(), OptionalInt.of(1), false,
                                false)),
                        row.syncs(), row.syncSteps(), Set.of(Timer.B), Set.of())), 0),
                tune.toneScale(), Optional.empty(), tune.detunes());
        String csv = Csv.write(Tunes.multi(one));
        String columns = "row,source,target,prescaler,count,timerReset,placeReset,deferred,"
                + "mapping,first,last,";
        assertTrue(csv.contains("### scale\ntarget,period,octave\ntone,268369920,512\n\n"),
                csv);
        assertTrue(csv.contains("### timerA\n" + columns + "stop\n0,1,31,4,0,1,1,,,0,1,\n"),
                csv);
        assertTrue(csv.contains("### timerB\n" + columns + "note,stop,claimRestore\n"
                + "0,,,,9,,,,,,,5,,1\n"), csv);
        assertTrue(csv.contains("### timerC\n" + columns + "detune,stop\n0,,,,9,,,,,,,1,\n"),
                csv);
    }

    /** The blocks of a tune are in any order, as long as a {@code step} is
     *  after its {@code detune}. A second {@code step} block continues the same
     *  detune, and a second {@code scale} block has the other scale. The
     *  {@code level} cell is for people (csv.md 1.8, 3.2, 3.13 to 3.15). */
    @Test
    void theBlocksOfScalesAndDetunesAreInAnyOrder() {
        String blocks = SIXTEEN.substring(SIXTEEN.indexOf("### scale"),
                SIXTEEN.indexOf("### registers"));
        String other = blocks.replace("tone,268369920,512\nbuzzer,2147483647,16384\n",
                        "buzzer,2147483647,16384\n\n### scale\noctave,period,x,target\n"
                                + "512,268369920,7,tone\n")
                .replace("0,-12\n1,0\n2,12\n", "7,-12\n\n### step\nstep\n0\n+12\n");
        assertEquals(Csv.read(SIXTEEN), Csv.read(SIXTEEN.replace(blocks, "") + "\n" + other));
        assertEquals(Csv.read(SIXTEEN), Csv.read(SIXTEEN.replace("### scale\n",
                "### scale\ntarget,period,octave\n\n### scale\n")), "a block without rows");
        assertEquals("tune 1 opens steps before any detune", wrong(SIXTEEN.replace(
                "### detune\nname\nflat\n\n", "")));
    }

    /** A multi without pitches is of version 15 (json.md 2.1). A file before
     *  version 16 has none, and the blocks {@code scale}, {@code detune} and
     *  {@code step} are unknown there. A column {@code note} or
     *  {@code detune} is an error of the form, after the columns for claims,
     *  and so is a target above 30 (csv.md 3.10, 5.1). */
    @Test
    void aFileBeforeVersion16HasNoPitches() {
        String plain = Csv.write(Csv.read(THIRTEEN));
        assertTrue(plain.startsWith("### multi\nformat,version,tunes\nymxs,15,1\n"), plain);
        assertEquals(plain, Csv.write(Csv.read(plain.replace("ymxs,15,1", "ymxs,16,1"))));
        String scale = SIXTEEN.substring(SIXTEEN.indexOf("### scale"),
                SIXTEEN.indexOf("### detune"));
        for (int version : List.of(3, 6, 7, 12, 13, 14, 15)) {
            String text = SIXTEEN.replace("ymxs,16,1", "ymxs," + version + ",1");
            String absent = ", which this form does not have";
            assertEquals("tune 1 opens a \"### scale\" table" + absent, wrong(text));
            assertEquals("tune 1 opens a \"### detune\" table" + absent,
                    wrong(text.replace(scale, "")));
            assertEquals("tune 1 opens a \"### step\" table" + absent, wrong(text.replace(
                    scale, "").replace("### detune\nname\nflat\n\n", "")));
        }
        String stop = "last,stop\n";
        for (int version : List.of(13, 14, 15)) {
            String text = THIRTEEN.replace("ymxs,13,1", "ymxs," + version + ",1");
            assertEquals("timerA note, and version " + version + " has no notes",
                    wrong(text.replace(stop, "last,detune,note\n")));
            assertEquals("timerA detune, and version " + version + " has no detunes",
                    wrong(text.replace(stop, "last,detune\n")));
            for (int target : List.of(31, 34, 35)) {
                assertEquals("target " + target + ", and version " + version
                        + " reaches 0 to 30", wrong(text.replace("0,1,8,50",
                                "0,1," + target + ",50")));
            }
        }
        assertEquals("timerA claim, and version 13 has no claims", wrong(THIRTEEN.replace(
                stop, "last,note,claim\n")));
        assertEquals("no target 35: a tune reaches 0 to 34", wrong(SIXTEEN.replace(
                "0,1,31,4", "0,1,35,4")));
        assertEquals("no target -1: a tune reaches 0 to 34", wrong(SIXTEEN.replace(
                "0,1,31,4", "0,1,-1,4")));
    }

    /** Each error of the form in a scale, a detune, or a cell of a note or a
     *  detune. A line of a scale is read in the order target, period, octave
     *  (csv.md 4.1, 5.1, 5.2). */
    @Test
    void eachErrorOfAScaleOrADetuneIsItsLine() {
        String either = ", and this form requires tone or buzzer";
        String whole = ", and this form requires a whole number";
        String tone = "tone,268369920,512\n";
        String buzzer = "buzzer,2147483647,16384\n";
        assertEquals("target is \"noise\"" + either, wrong(SIXTEEN.replace(tone,
                "noise,x,512\n")), "the target, then the period");
        assertEquals("target is \" tone\"" + either, wrong(SIXTEEN.replace(tone, " " + tone)));
        assertEquals("target is \"\"" + either, wrong(SIXTEEN.replace(
                "target,period,octave", "voice,period,octave")));
        assertEquals("tune 1 sets the tone scale twice", wrong(SIXTEEN.replace(buzzer,
                "tone,x,512\n")));
        assertEquals("tune 1 sets the buzzer scale twice", wrong(SIXTEEN.replace(
                "### detune\nname\nflat\n", "### scale\ntarget,period,octave\n" + buzzer
                        + "\n### detune\nname\nflat\n")), "the block after it has it again");
        assertEquals("period is \"x\"" + whole, wrong(SIXTEEN.replace(tone, "tone,x,y\n")),
                "the period, then the octave");
        assertEquals("octave is \"1.5\"" + whole, wrong(SIXTEEN.replace(tone,
                "tone,268369920,1.5\n")));
        assertEquals("octave is \"\"" + whole, wrong(SIXTEEN.replace(tone,
                "tone,268369920\n")));
        assertEquals("tune 1 opens a detune with 0 rows, and one row opens it",
                wrong(SIXTEEN.replace("name\nflat\n", "name\n")));
        assertEquals("tune 1 opens a detune with 2 rows, and one row opens it",
                wrong(SIXTEEN.replace("name\nflat\n", "name\nflat\nsharp\n")));
        assertEquals("step is \"\"" + whole, wrong(SIXTEEN.replace("1,-1\n2,0\n",
                "1,\n2,0\n")));
        assertEquals("step is \"-\"" + whole, wrong(SIXTEEN.replace("1,-1\n2,0\n",
                "1,-\n2,0\n")));
        assertEquals("note is \"C4\"" + whole, wrong(SIXTEEN.replace(",5000,2,\n",
                ",C4,x,\n")), "the note, then the detune");
        assertEquals("detune is \"x\"" + whole, wrong(SIXTEEN.replace(",5000,2,\n",
                ",5000,x,2\n")), "the detune, then the stop");
        for (String column : List.of("note", "detune")) {
            assertEquals("row 7 stops Timer D and sets " + column
                    + ", and a stop sets no field", wrong(SIXTEEN.replaceFirst(
                            "7(,{13}1\n)$", column.equals("note") ? "7,,,,,,,,,,,0,,1\n"
                                    : "7,,,,,,,,,,,,1,1\n")));
        }
    }

    /** A detune of the empty name is a row with one empty cell, which is
     *  written as {@code ""} (csv.md 2.1, 2.5). A name with a line feed in it
     *  cannot be written (csv.md 5.4). */
    @Test
    void aDetuneNameIsWrittenAsATransformationNameIs() {
        Tune tune = TextTest.pitches();
        assertTrue(SIXTEEN.contains("### detune\nname\n\"\"\n\n### step\n"));
        Tune two = new Tune(tune.metadata(), tune.rate(),
                tune.sources(), tune.transformations(), tune.table(),
                tune.toneScale(), tune.buzzerScale(), List.of(tune.detunes().get(0),
                        new Detune("two\nlines", List.of(0, 0, 0)), tune.detunes().get(2)));
        assertEquals("a value with a line feed or a carriage return in it, which this form"
                + " cannot write: two\\nlines", String.valueOf(assertThrows(
                        IllegalArgumentException.class, () -> Csv.write(Tunes.multi(two)))
                        .getMessage()));
    }

    // -------------------- the level part and the shape part, version 17

    /** The tables of {@link TextTest#parts}. */
    private static final String SEVENTEEN = """
            ### multi
            format,version,tunes
            ymxs,17,1

            ### tune
            title,composer,writer,rate,rows,repeat
            parts,,t,50,6,0

            ### source
            name,repeat
            triangle,0

            ### value
            row,value
            0,0
            1,1
            2,2
            3,1

            ### source
            name,repeat
            buzzer,0

            ### value
            row,value1,value2
            0,0,0
            1,1,1
            2,2,0

            ### transformation
            name
            half

            ### entry
            key,entry
            0,0
            1,0
            2,1

            ### transformation
            name
            shapes

            ### entry
            key,entry
            0,8
            1,10

            ### scale
            target,period,octave
            tone,268369920,512
            buzzer,2147483647,16384

            ### detune
            name
            two

            ### step
            level,step
            0,0
            1,12

            ### detune
            name
            three

            ### step
            level,step
            0,-1
            1,0
            2,1

            ### registers
            row,r0,r1,r2,r3,r4,r5,r6,r7,r8,r9,r10,r11,r12,r13
            0,,,,,,,,56,,,,,,

            ### timerA
            row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
            0,1,31,50,60,1,1,,level:1,,,700,1,
            1,,,,,,,,r8:2 level:1 shape:2,,,,,
            2,,,,,,,,level:0,,,,2,
            4,,,,,,,,shape:0,,,,,
            5,,,,,,,,,,,,,1

            ### timerD
            row,source,target,prescaler,count,timerReset,placeReset,deferred,mapping,first,last,note,detune,stop
            0,2,34,50,61,1,1,,shape:2,,,5000,2,
            1,,,,,,,,level:1,,,,,
            5,,,,,,,,,,,,,1
            """;

    /** The pairs {@code level:k} and {@code shape:k} come after those of the
     *  registers. A line with only one of the two is a change. A reader
     *  allows the pairs in any order (csv.md 3.10, 6.3). */
    @Test
    void theLevelPartAndTheShapePartCrossTheTables() {
        Multi multi = Tunes.multi(TextTest.parts());
        assertEquals(SEVENTEEN, Csv.write(multi));
        assertEquals(multi, Csv.read(SEVENTEEN), "the tables read back");
        String json = Text.write(multi);
        assertEquals(json, Text.write(Csv.read(Csv.write(Text.read(json)))),
                "JSON to CSV and back is the same text");
        assertEquals(multi, Csv.read(saved(SEVENTEEN)), "a spreadsheet has saved the file");
        assertEquals(multi, Csv.read(SEVENTEEN.replace("r8:2 level:1 shape:2",
                " shape:+2  level:1\tr8:2 ")), "the pairs in another order");
        String plain = Csv.write(Tunes.multi(TextTest.pitches()));
        assertEquals(plain, Csv.write(Csv.read(plain.replace("ymxs,16,1", "ymxs,17,1"))),
                "a file of version 17 without the two parts");
    }

    /** Before version 17 a pair is {@code rN:k}, and {@code level:k} and
     *  {@code shape:k} are errors (csv.md 3.10, 5.1). */
    @Test
    void aFileBeforeVersion17HasNoLevelPartAndNoShapePart() {
        for (int version = 13; version <= 16; version++) {
            for (String cell : List.of("level:0", "shape:0", "r8:0 level:0")) {
                assertEquals("mapping is \"" + cell + "\", and this form requires pairs rN:k",
                        wrong(THIRTEEN.replace("ymxs,13,1", "ymxs," + version + ",1").replace(
                                "1,,,,61,,,,,,,", "1,,,,61,,,," + cell + ",,,")));
            }
        }
    }

    /** Each error of the form in a cell with one of the two parts (csv.md
     *  3.10, 5.1). A transformation that the tune does not have is an error of
     *  the structure (5.3). */
    @Test
    void eachErrorOfALevelPartOrAShapePartIsItsLine() {
        String mapped = "r8:2 level:1 shape:2";
        for (String cell : List.of(" ", "level", "level:", "level:x", "Level:1", "levels:1",
                "shape", "shape:1.5", "r8:2 shape", "r14:1", "note:1", ":1", "level:1:2")) {
            assertEquals("mapping is \"" + cell + "\", and this form requires pairs rN:k,"
                    + " level:k or shape:k", wrong(SEVENTEEN.replace(mapped, "\"" + cell
                            + "\"")), cell);
        }
        for (String name : List.of("r8", "level", "shape")) {
            String cell = mapped + " " + name + ":0";
            assertEquals("mapping is \"" + cell + "\", and it sets " + name + " twice",
                    wrong(SEVENTEEN.replace(mapped, cell)));
        }
        assertEquals("row 5 stops Timer A and sets mapping, and a stop sets no field",
                wrong(SEVENTEEN.replace("5,,,,,,,,,,,,,1\n\n", "5,,,,,,,,shape:0,,,,,1\n\n")));
        assertEquals("tune 1: row 1: Timer A: a mapping through transformation 3, and the tune"
                + " has 2\ntune 1: row 1: Timer A: a mapping through transformation -1, and the"
                + " tune has 2", wrong(SEVENTEEN.replace(mapped, "level:3 shape:-1")));
    }
}
