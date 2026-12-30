package org.ymxs.ym;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Random;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.ymxs.Check;
import org.ymxs.Chip;
import org.ymxs.Json;
import org.ymxs.Tunes;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Target;
import org.ymxs.Text;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Tune;

/**
 * Tests the conversion of a dump to a tune. {@link Dumps} builds the dumps,
 * so that a test shows what is in them.
 */
final class ReadTest {

    private static Tune read(Dumps dumped) {
        return Read.of(Dump.read(dumped.bytes()), "a test", OptionalInt.of(0)).tune();
    }

    @Test
    void theHeaderReachesTheTune() {
        Tune tune = read(new Dumps(2, 0, List.of()));
        assertEquals("a tune", tune.metadata().title());
        assertEquals("a composer", tune.metadata().composer());
        assertEquals("a test", tune.metadata().writer());
        assertEquals(50, tune.rate());
        assertEquals(2, Tunes.size(tune.table()));
        assertEquals(OptionalInt.of(0), tune.table().repeat());
    }

    @Test
    void aRegisterIsSetWhereTheDumpMovesIt() {
        Dumps dumped = new Dumps(4, 0, List.of())
                .set(0, 0, 200).set(1, 0, 200).set(2, 0, 201).set(3, 0, 201);
        for (int f = 0; f < 4; f++) {
            dumped.set(f, 8, 15);
        }
        Tune tune = read(dumped);
        assertEquals(200, Tunes.rows(tune).get(0).registers().get(Register.R0),
                "the row the tune repeats to sets every register");
        assertTrue(!Tunes.rows(tune).get(1).registers().containsKey(Register.R0),
                "a row the dump does not move sets no register");
        assertEquals(201, Tunes.rows(tune).get(2).registers().get(Register.R0));
        assertTrue(!Tunes.rows(tune).get(3).registers().containsKey(Register.R0));
    }

    @Test
    void aSquareWaveBecomesASourceOfALevelAndASilence() {
        Dumps dumped = new Dumps(8, 0, List.of()).set(2, 8, 12).set(3, 8, 12)
                .set(4, 8, 12).set(5, 8, 12).set(6, 8, 9).set(7, 8, 9);
        for (int f = 2; f <= 5; f++) {
            dumped.slot0(f, 1, 0, 1, 100);
        }
        Tune tune = read(dumped);

        assertEquals(1, tune.sources().size());
        Source source = assertInstanceOf(Source.class, tune.sources().get(0));
        assertEquals(List.of(12, 0), values(source));
        assertEquals(OptionalInt.of(0), source.table().repeat());

        assertEquals(java.util.EnumSet.of(Timer.A), Tunes.timers(tune));
        Start start = assertInstanceOf(Start.class,
                Tunes.rows(tune).get(2).operations().get(Timer.A));
        assertEquals(Tunes.setting(Register.R8), start.target().orElseThrow());
        assertEquals(Prescaler.BY_4, start.change().prescaler().orElseThrow());
        assertEquals(100, start.change().count().orElseThrow());
        assertTrue(start.change().timerReset(), "the timer was stopped, so it runs a whole"
                + " period");
        assertTrue(start.change().placeReset(), "no wave ran before it, so the place goes to"
                + " row 0");

        for (int f = 3; f <= 5; f++) {
            assertTrue(Tunes.rows(tune).get(f).operations().isEmpty(),
                    "row " + f + " leaves the timer alone: the wave runs on unchanged");
        }
        assertInstanceOf(Stop.class, Tunes.rows(tune).get(6).operations().get(Timer.A));
        assertTrue(!Tunes.rows(tune).get(2).registers().containsKey(Register.R8),
                "the wave owns the volume, so no row sets it while it runs");
        assertEquals(9, Tunes.rows(tune).get(6).registers().get(Register.R8),
                "the row that stops it sets the register back, to the value the dump"
                        + " has there");
    }

    @Test
    void aRecordingBecomesASourceOfItsLevelsAndAClosingRow() {
        byte[] sample = {(byte) 0x00, (byte) 0x40, (byte) 0xF0, (byte) 0x80};
        Dumps dumped = new Dumps(6, 0, List.of(sample));
        dumped.slot1(1, 2, 1, 1, 100).set(1, 9, 0);
        Tune tune = read(dumped);

        assertEquals(1, tune.sources().size());
        Source source = assertInstanceOf(Source.class, tune.sources().get(0));
        assertEquals(List.of(0, 11, 15, 13, 13), values(source),
                "the nearest level of each byte of the sample, and a closing row at mid-scale");
        assertEquals(OptionalInt.empty(), source.table().repeat(), "a recording plays once");

        Start start = assertInstanceOf(Start.class,
                Tunes.rows(tune).get(1).operations().get(Timer.D));
        assertEquals(Tunes.setting(Register.R9), start.target().orElseThrow());
        assertEquals(0b010010, Tunes.rows(tune).get(1).registers().get(Register.R7),
                "a recording silences the tone and noise of its voice while it runs, which"
                        + " for voice B is bits 1 and 4");
    }

    /** The values of recording 0 of a dump with this sample and these
     *  attributes (ym.md 2.1, 5.1). */
    private static List<Integer> recorded(int attributes, byte... sample) {
        byte[] dump = new Dumps(2, 0, List.of(sample)).slot1(0, 2, 1, 1, 100).bytes();
        dump[19] = (byte) attributes;
        return values(Read.of(Dump.read(dump), "a test").sources().get(0));
    }

    /** Linear sound becomes the nearest levels. Its silence, 128, is level 13,
     *  which is also the closing row (ym.md 2.2, 5.1). */
    @Test
    void linearSoundBecomesTheNearestLevels() {
        assertEquals(List.of(0, 11, 13, 14, 15, 13),
                recorded(0, (byte) 0, (byte) 64, (byte) 128, (byte) 192, (byte) 255));
    }

    /** The amplitude of a level, where a byte of linear sound is its amplitude
     *  (ym.md 2.2). */
    private static double amplitude(int level) {
        return level == 0 ? 0 : 255 * Math.pow(2, (level - 15) / 2.0);
    }

    /** The level whose amplitude is nearest to a byte of linear sound. */
    private static int nearest(int value) {
        int nearest = 0;
        for (int level = 1; level <= 15; level++) {
            if (Math.abs(amplitude(level) - value) < Math.abs(amplitude(nearest) - value)) {
                nearest = level;
            }
        }
        return nearest;
    }

    /** Each of the 256 bytes becomes its level: the nearest one, or the low
     *  four bits where attribute bit 2 is set (ym.md 2.2). */
    @Test
    void everyByteOfASampleBecomesItsLevel() {
        byte[] sample = new byte[256];
        List<Integer> linear = new ArrayList<>();
        List<Integer> levels = new ArrayList<>();
        for (int value = 0; value < sample.length; value++) {
            sample[value] = (byte) value;
            linear.add(nearest(value));
            levels.add(value & 15);
        }
        linear.add(13);
        levels.add(13);
        assertEquals(linear, recorded(0, sample));
        assertEquals(levels, recorded(4, sample));
    }

    /** The limits in the document are the smallest bytes whose nearest level
     *  is 1 to 15, and the formula beside them is the one of this test (ym.md
     *  2.2). */
    @Test
    void theDocumentHasTheLimitsOfTheLevels() throws IOException {
        List<String> limits = new ArrayList<>();
        for (int value = 1; value < 256; value++) {
            if (nearest(value) > nearest(value - 1)) {
                limits.add(String.valueOf(value));
            }
        }
        assertEquals(15, limits.size());
        String document = Files.readString(Path.of("doc/ym.md"));
        String clause = document.substring(document.indexOf("**2.2 "),
                document.indexOf("**2.3 "));
        assertTrue(clause.contains("\n    " + String.join(", ", limits) + "\n"), clause);
        assertTrue(clause.contains("`255 × 2^((L - 15) / 2)`"), clause);
    }

    @Test
    void aTuneReadFromADumpWritesAsTheTextForm() {
        Dumps dumped = new Dumps(4, 0, List.of()).set(0, 0, 100).set(2, 0, 101);
        dumped.slot0(1, 1, 0, 2, 50).set(1, 8, 9);
        Multi multi = Tunes.multi(read(dumped));
        String text = Text.write(multi);
        assertEquals(multi, Text.read(text));
        assertEquals(text, Text.write(Text.read(text)));
    }

    /** A start and a change set only the fields that their timer does not
     *  have already, also when the tune repeats (tools.md 9.1; SPEC.md 1.7).
     */
    @Test
    void anOperationSetsTheFieldsItsTimerKeepsOtherwise() {
        Tune tune = Read.of(Dump.read(Dumps.lean().bytes()), "a test", OptionalInt.of(8))
                .tune();
        Start first = assertInstanceOf(Start.class,
                Tunes.rows(tune).get(2).operations().get(Timer.A));
        assertEquals(Tunes.setting(Register.R8), first.target().orElseThrow());
        assertEquals(Prescaler.BY_4, first.change().prescaler().orElseThrow());
        assertEquals(100, first.change().count().orElseThrow());
        assertEquals(java.util.Optional.empty(), first.change().cut(), "the whole table");
        Start again = assertInstanceOf(Start.class,
                Tunes.rows(tune).get(5).operations().get(Timer.A));
        assertTrue(again.target().isEmpty() && again.change().prescaler().isEmpty()
                && again.change().count().isEmpty(), "the timer keeps all three: " + again);
        Change bend = assertInstanceOf(Change.class,
                Tunes.rows(tune).get(7).operations().get(Timer.A));
        assertTrue(bend.prescaler().isEmpty(), bend.toString());
        assertEquals(120, bend.count().orElseThrow());
        Start repeat = assertInstanceOf(Start.class,
                Tunes.rows(tune).get(8).operations().get(Timer.A));
        assertTrue(repeat.target().isEmpty() && repeat.change().prescaler().isEmpty(),
                repeat.toString());
        assertEquals(120, repeat.change().count().orElseThrow(),
                "the loop reaches row 8 at the count 130 of row 10");
    }

    /** A tune repeats to the loop frame of the dump, which can be the last
     *  row, and to row 0 where that is past the last row (ym.md 8.3). */
    @Test
    void aLoopFramePastTheLastRowIsRowZero() {
        int[][] cases = {{0, 0}, {7, 7}, {8, 0}, {9, 0}, {-1, 0}};
        for (int[] one : cases) {
            Dump.Song song = Dump.read(Dumps.looping(8, one[0]).bytes());
            assertEquals(one[1], Read.row(song), "loop frame " + song.loopFrame());
            assertEquals(OptionalInt.of(one[1]), Read.of(song, "a test").table().repeat());
        }
    }

    /** A caller can select the repeat row, or none for a tune that plays
     *  once. A row outside the dump is an error (ym.md 8.2). */
    @Test
    void aRowOutsideTheDumpIsAnError() {
        Dump.Song song = Dump.read(Dumps.looping(8, 0).bytes());
        for (int row : new int[] {8, 9, Integer.MAX_VALUE, -1}) {
            IllegalArgumentException no = assertThrows(IllegalArgumentException.class,
                    () -> Read.of(song, "a test", OptionalInt.of(row)));
            assertEquals("row " + row + " is outside the dump, whose rows are 0 to 7",
                    no.getMessage());
        }
        for (OptionalInt row : List.of(OptionalInt.of(7), OptionalInt.empty())) {
            assertEquals(row, Read.of(song, "a test", row).tune().table().repeat());
        }
    }

    /** The slots with a sinus and those with a sample that the dump does not
     *  have are counted separately, and their sum is the number of dropped
     *  slots (ym.md 9). */
    @Test
    void aSinusAndAMissingSampleAreTwoCounts() {
        Read.Said said = Read.of(Dump.read(Dumps.unread(0).bytes()), "a test",
                OptionalInt.of(0)).said();
        assertEquals(new Read.Said(2, 1, 0, 0), said);
        assertEquals(3, said.dropped());
    }

    /** The name and author of a dump are copied as they are, with their
     *  spaces, and sample N is the source {@code recording N} (ym.md 5.1,
     *  8.1). */
    @Test
    void theTextsAndTheNameOfARecordingAreThoseOfTheDump() {
        Dumps dumped = new Dumps(2, 0, List.of(new byte[] {(byte) 0x40}))
                .named("  a tune ", " a composer  ").slot1(0, 2, 1, 1, 100);
        Tune tune = read(dumped);
        assertEquals("  a tune ", tune.metadata().title());
        assertEquals(" a composer  ", tune.metadata().composer());
        assertEquals("recording 0", tune.sources().get(0).name());
    }

    /** The values that the rows set in this register, by row. */
    private static Map<Integer, Integer> sets(Tune tune, Register register) {
        Map<Integer, Integer> out = new TreeMap<>();
        for (int at = 0; at < Tunes.size(tune.table()); at++) {
            Integer value = Tunes.rows(tune).get(at).registers().get(register);
            if (value != null) {
                out.put(at, value);
            }
        }
        return out;
    }

    /** The tune of a dump at its loop frame, which is within all rules for
     *  writers (SPEC.md 6). */
    private static Tune within(Dumps dumped) {
        Tune tune = Read.of(Dump.read(dumped.bytes()), "a test");
        assertEquals(List.of(), Check.of(tune));
        assertEquals(List.of(), Check.writing(tune));
        return tune;
    }

    /** A row leaves out the period of a tone with volume 0 or its bit in R7
     *  set. The next row in which the tone is heard sets it, where the value
     *  has changed (ym.md 6.6). */
    @Test
    void aRowLeavesOutThePeriodOfASilentTone() {
        Dumps dumped = new Dumps(8, 0, List.of());
        int[] volumes = {0, 0, 10, 10, 0, 16, 10, 10};
        for (int f = 0; f < 8; f++) {
            dumped.set(f, 0, 100 + f).set(f, 1, 2).set(f, 7, f == 7 ? 57 : 56)
                    .set(f, 8, volumes[f]);
        }
        Tune tune = within(dumped);
        assertEquals(Map.of(2, 102, 3, 103, 5, 105, 6, 106), sets(tune, Register.R0),
                "volume 16 is the envelope, and row 7 has the tone off");
        assertEquals(Map.of(2, 2), sets(tune, Register.R1), "row 5 has the same value");
    }

    /** R6 is left out where the noise of all three voices is silent. */
    @Test
    void aRowLeavesOutThePeriodOfSilentNoise() {
        Dumps dumped = new Dumps(6, 0, List.of());
        int[] volumes = {0, 9, 9, 0, 9, 9};
        for (int f = 0; f < 6; f++) {
            dumped.set(f, 6, 1 + f).set(f, 7, f == 5 ? 0b111000 : 0b101000).set(f, 8, 12)
                    .set(f, 9, volumes[f]);
        }
        assertEquals(Map.of(1, 2, 2, 3, 4, 5), sets(within(dumped), Register.R6),
                "voice B alone has noise, up to row 4");
    }

    /** An effect on the volume counts as heard, also where the dump has 0
     *  there. A recording mutes its voice, so that its tone is silent. */
    @Test
    void anEffectSelectsWhetherATonePeriodIsLeftOut() {
        Dumps square = new Dumps(4, 0, List.of());
        Dumps recording = new Dumps(4, 0, List.of(new byte[] {0x40, 0x70}));
        for (int f = 0; f < 4; f++) {
            square.set(f, 0, 100 + f).set(f, 7, 56);
            recording.set(f, 2, 50 + f).set(f, 7, 56).set(f, 9, 10);
        }
        square.slot0(1, 1, 0, 1, 100).slot0(2, 1, 0, 1, 100);
        recording.slot1(1, 2, 1, 1, 100).set(1, 9, 0);
        assertEquals(Map.of(1, 101, 2, 102), sets(within(square), Register.R0));
        assertEquals(Map.of(0, 50, 2, 52, 3, 53), sets(within(recording), Register.R2));
    }

    /** The repeat row leaves it out too. The first row after it in which the
     *  tone is heard sets the period also where the value is the same, so
     *  that both passes have it. */
    @Test
    void theFirstRowThatIsHeardAfterTheRepeatRowSetsThePeriod() {
        Dumps dumped = new Dumps(6, 3, List.of());
        for (int f = 0; f < 6; f++) {
            dumped.set(f, 0, 100).set(f, 7, 56).set(f, 8, f == 3 ? 0 : 10);
        }
        assertEquals(Map.of(0, 100, 4, 100), sets(within(dumped), Register.R0));
    }

    /** In random dumps every register has the value of the dump at each row
     *  of two passes, except for the period of a silent tone or of silent
     *  noise. */
    @Test
    void everyPeriodThatIsHeardIsThatOfTheDump() {
        Random random = new Random(5);
        int older = 0;
        for (int one = 0; one < 200; one++) {
            int rows = 1 + random.nextInt(24);
            int[][] frames = new int[rows][13];
            Dumps dumped = new Dumps(rows, random.nextInt(rows), List.of());
            for (int f = 0; f < rows; f++) {
                for (int r = 0; r < 13; r++) {
                    frames[f][r] = f > 0 && random.nextInt(3) > 0 ? frames[f - 1][r]
                            : r >= 8 && r <= 10 ? Math.max(0, random.nextInt(34) - 16)
                            : random.nextInt(r == 7 ? 64 : r % 2 == 1 && r < 6 ? 16 : 32);
                    dumped.set(f, r, frames[f][r]);
                }
            }
            Tune tune = within(dumped);
            int[] chip = new int[13];
            int repeat = tune.table().repeat().orElseThrow();
            for (int at = 0; at < 2 * rows - repeat; at++) {
                int f = at < rows ? at : at - rows + repeat;
                Tunes.rows(tune).get(f).registers().forEach(
                        (register, value) -> chip[Chip.number(register)] = value);
                int off = frames[f][7];
                for (int v = 0; v < 3; v++) {
                    off |= frames[f][8 + v] == 0 ? 0b001001 << v : 0;
                }
                for (int r = 0; r < 13; r++) {
                    boolean silent = r < 6 ? (off >> r / 2 & 1) == 1
                            : r == 6 && off >> 3 == 7;
                    if (!silent) {
                        assertEquals(frames[f][r], chip[r], "dump " + one + ", R" + r
                                + " at row " + at);
                    } else if (chip[r] != frames[f][r]) {
                        older++;
                    }
                }
            }
        }
        assertTrue(older > 1000, older + " values are older than the dump; the check is asleep");
    }

    /** The values of a source with one value a row. */
    private static List<Integer> values(Source source) {
        return source.table().rows().stream().map(row -> row.get(0)).toList();
    }

    /** The tune of a dump has no transformations. Every start leaves the
     *  mapping as it is, which is the identity for every register, so no
     *  timer has a mapping (tools.md 9.1, ym.md 7.4). */
    @Test
    void everyStartOfADumpLeavesTheIdentity() {
        Dumps dumped = new Dumps(8, 0, List.of()).set(2, 8, 12).set(3, 8, 12)
                .set(4, 8, 12).set(5, 8, 12).set(6, 8, 9).set(7, 8, 9);
        for (int f = 2; f <= 5; f++) {
            dumped.slot0(f, 1, 0, 1, 100);
        }
        Tune tune = read(dumped);
        int starts = 0;
        for (var row : Tunes.rows(tune)) {
            for (var effect : row.operations().values()) {
                if (effect instanceof Start start) {
                    assertEquals(java.util.Map.of(), start.change().mapping());
                    starts++;
                }
            }
        }
        assertEquals(1, starts, "the square starts once");
        assertEquals(List.of(), tune.transformations());
        String text = Text.write(Tunes.multi(tune)).replaceAll("\\s+", " ");
        assertTrue(text.contains("\"version\": " + Json.ONE_COLUMN + ","), text);
        assertTrue(text.contains("\"transformations\": [],"), text);
        assertTrue(!text.contains("\"mapping\""), text);
    }

    @Test
    void anArchiveThatWillNotUnpackIsSaidToBeOne() {
        // the header of an -lh5- archive without a file after it
        byte[] archive = new byte[22];
        archive[0] = 0x22;
        archive[2] = '-';
        archive[3] = 'l';
        archive[4] = 'h';
        archive[5] = '5';
        archive[6] = '-';
        Dump.Unreadable no = assertThrows(Dump.Unreadable.class, () -> Dump.read(archive));
        assertTrue(String.valueOf(no.getMessage()).contains("does not unpack"),
                String.valueOf(no.getMessage()));
    }

    /** A dump can have as many frames as a tune can have rows (ym.md 3,
     *  SPEC.md 1.4). */
    @Test
    void aDumpHasAtMostTheRowsOfATune() {
        assertEquals(1048576, Dump.read(ym3(Tunes.MOST_ROWS)).frames());
        Dump.Unreadable no = assertThrows(Dump.Unreadable.class,
                () -> Dump.read(ym3(Tunes.MOST_ROWS + 1)));
        assertEquals("a frame count of 1048577", no.getMessage());
    }

    /** A YM3! dump of {@code frames} silent frames (ym.md 2.6). */
    private static byte[] ym3(int frames) {
        byte[] dump = new byte[4 + 14 * frames];
        System.arraycopy("YM3!".getBytes(StandardCharsets.US_ASCII), 0, dump, 0, 4);
        return dump;
    }

    @Test
    void aFileThatIsNotADumpIsSaidToBeNone() {
        Dump.Unreadable no = assertThrows(Dump.Unreadable.class,
                () -> Dump.read("not a dump at all".getBytes(StandardCharsets.US_ASCII)));
        assertTrue(String.valueOf(no.getMessage()).contains("not a YM3!, YM3b, YM5! or YM6! dump"),
                String.valueOf(no.getMessage()));
    }
}
