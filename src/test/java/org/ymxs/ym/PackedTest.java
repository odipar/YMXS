package org.ymxs.ym;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.ymxs.Text;
import org.ymxs.Tunes;
import org.ymxs.YMXS.Tune;

/**
 * Unpacks a {@code .ym} file, an archive with a dump in it.
 *
 * <p>{@code src/test/resources/packed.ym} has the tune of
 * {@code doc/tunes/circus.json} in 162 bytes of {@code -lh5-}, so the result
 * can be compared with that file.
 */
final class PackedTest {

    private static final Path PACKED = Path.of("src/test/resources/packed.ym");

    @Test
    void anArchiveReadsAsTheDumpInsideIt() throws IOException {
        byte[] archive = Files.readAllBytes(PACKED);
        assertTrue(Lha.isArchive(archive), "the fixture is an archive");
        Dump.Song song = Dump.read(archive);
        assertEquals("YM5!", song.format());
        assertEquals(4, song.frames());
        assertEquals(50, song.playerHz());
    }

    @Test
    void theTuneInsideIsTheOneReadAnotherWay() throws IOException {
        Tune packed = Read.of(Dump.read(Files.readAllBytes(PACKED)), "ym-to-ymxs",
                OptionalInt.of(0)).tune();
        Tune read = Text.read(Files.readString(Path.of("doc/tunes/circus.json")))
                .tunes().get(0);
        assertEquals(read, packed, "the archive has the tune doc/tunes/circus.json does");
        assertEquals(4, Tunes.size(packed.table()));
    }

    @Test
    void aDumpThatIsNotPackedReadsToo() throws IOException {
        byte[] dump = Lha.unpack(Files.readAllBytes(PACKED));
        assertTrue(!Lha.isArchive(dump), "what comes out is not an archive");
        assertEquals(4, Dump.read(dump).frames(), "and it reads as it is");
    }

    /** Replaces each byte of the packed data in turn. The archive must then
     *  unpack to the same dump, or have one of three errors of ym.md 3.1. */
    @Test
    void aDamagedMemberIsAnErrorOfTheArchive() throws IOException {
        byte[] archive = Files.readAllBytes(PACKED);
        byte[] dump = Lha.unpack(archive);
        int tables = 0;
        int ends = 0;
        int others = 0;
        for (int at = (archive[0] & 0xFF) + 2; at < archive.length; at++) {
            for (int value : new int[] {0x00, 0x55, 0xAA, 0xFF}) {
                byte[] damaged = archive.clone();
                damaged[at] = (byte) value;
                try {
                    assertArrayEquals(dump, Lha.unpack(damaged));
                } catch (IllegalArgumentException no) {
                    if ("LHA code table is damaged".equals(no.getMessage())) {
                        tables++;
                    } else if ("LHA member has a wrong CRC".equals(no.getMessage())) {
                        others++;
                    } else {
                        assertEquals("LHA member is truncated", no.getMessage());
                        ends++;
                    }
                }
            }
        }
        assertTrue(tables > 10, tables + " damaged tables; the check is asleep");
        assertTrue(ends > 0, ends + " short members; the check is asleep");
        assertTrue(others > 10, others + " other dumps; the check is asleep");
    }

    /** The end of an archive with zeros in place of its bytes, as after a
     *  download that was broken off, can have a block of 0 codes. */
    @Test
    void aBlockOfNoCodesIsAnErrorOfTheArchive() throws IOException {
        byte[] archive = Files.readAllBytes(PACKED);
        Arrays.fill(archive, archive.length - 42, archive.length, (byte) 0);
        IllegalArgumentException no = assertThrows(IllegalArgumentException.class,
                () -> Lha.unpack(archive));
        assertEquals("LHA code table is damaged", no.getMessage());
    }

    @Test
    void somethingThatIsNeitherIsSaidToBeNeither() {
        Dump.Unreadable no = assertThrows(Dump.Unreadable.class,
                () -> Dump.read("not a dump and not an archive".getBytes(
                        java.nio.charset.StandardCharsets.US_ASCII)));
        assertTrue(String.valueOf(no.getMessage()).contains("not a YM3!, YM3b, YM5! or YM6! dump"),
                String.valueOf(no.getMessage()));
    }
}
