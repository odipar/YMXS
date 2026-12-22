package org.ymxs.ym;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.ymxs.Text;
import org.ymxs.Tunes;
import org.ymxs.YMXS.Tune;

/**
 * A {@code .ym} as distributed: an archive containing the dump.
 *
 * <p>{@code src/test/resources/packed.ym} is 162 bytes of {@code -lh5-},
 * and the tune inside it is the one in {@code doc/tunes/circus.json}, so
 * the result of the unpacking is compared against a tune read another way.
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

    /** Every byte of the member in turn is replaced: the archive unpacks
     *  or has one of the two lines of ym.md 3.1, and ends either way. */
    @Test
    void aDamagedMemberIsAnErrorOfTheArchive() throws IOException {
        byte[] archive = Files.readAllBytes(PACKED);
        int tables = 0;
        int ends = 0;
        for (int at = (archive[0] & 0xFF) + 2; at < archive.length; at++) {
            for (int value : new int[] {0x00, 0x55, 0xAA, 0xFF}) {
                byte[] damaged = archive.clone();
                damaged[at] = (byte) value;
                try {
                    assertEquals(153, Lha.unpack(damaged).length);
                } catch (IllegalArgumentException no) {
                    if ("LHA code table is damaged".equals(no.getMessage())) {
                        tables++;
                    } else {
                        assertEquals("LHA member is truncated", no.getMessage());
                        ends++;
                    }
                }
            }
        }
        assertTrue(tables > 10, tables + " damaged tables; the check is asleep");
        assertTrue(ends > 0, ends + " short members; the check is asleep");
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
