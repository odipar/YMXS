package org.ymxs.ym;

import java.nio.charset.StandardCharsets;
import org.ymxs.Tunes;

/**
 * A YM3!/YM3b/YM5!/YM6! register dump, read in the terms of the file.
 *
 * <p>The YM5 layout is a fixed header, extra data, the digidrum samples,
 * three strings ended by a zero, and then the frames: either sixteen vectors
 * of one register each, or one record of sixteen bytes a frame. Both come out
 * as sixteen register vectors.
 *
 * <p>A YM3 dump opens with the frames: fourteen vectors of one register each
 * follow the four bytes of the format, and under YM3b a long after them is
 * the frame the dump repeats to. See {@link #ym3}.
 *
 * <p>A distributed {@code .ym} is usually an archive containing the dump,
 * and {@link Lha} unpacks one, so both forms read here.
 */
public final class Dump {

    /** The header fields, the frames as read, and the samples as
     *  stored.
     *
     *  <p>{@code registers[r][frame]} is R{@code r} as the file has it,
     *  all sixteen: the two I/O ports are where this format files an
     *  effect's timer count.
     *
     * @param format YM3!, YM3b, YM5! or YM6!
     * @param frames how many frames the dump runs
     * @param playerHz how often the dump's player was called
     * @param loopFrame the frame the dump repeats to
     * @param attributes the header's flag bits
     * @param drums the digidrum samples as stored
     * @param name what the dump calls the tune
     * @param author the author the dump records
     * @param comment the comment the dump records, its line breaks line feeds
     * @param registers the frames, a vector a register
     */
    public record Song(String format, int frames, int playerHz, long loopFrame,
                       long attributes, byte[][] drums, String name, String author,
                       String comment, byte[][] registers) {

        /** A song with an empty comment. */
        public Song(String format, int frames, int playerHz, long loopFrame,
                    long attributes, byte[][] drums, String name, String author,
                    byte[][] registers) {
            this(format, frames, playerHz, loopFrame, attributes, drums, name, author, "",
                    registers);
        }

        /** The registers in the file, R0 to R15. */
        public static final int REGISTERS = 16;

        /** Attribute bit 2: the samples are one four-bit value a byte. */
        public static final int DRUMS_ARE_4_BIT = 4;
    }

    /** What this reader cannot read. */
    public static final class Unreadable extends RuntimeException {
        public Unreadable(String said) {
            super(said);
        }
    }

    private final byte[] data;
    private int at;

    private Dump(byte[] data) {
        this.data = data;
    }

    /** The song in {@code data}.
     *
     * @throws Unreadable where it is not a YM3!, YM3b, YM5! or YM6! dump
     */
    public static Song read(byte[] data) {
        if (Lha.isArchive(data)) {
            try {
                data = Lha.unpack(data);
            } catch (IllegalArgumentException no) {
                throw new Unreadable("this is an archive with a dump inside, and it does"
                        + " not unpack: " + no.getMessage());
            }
        }
        return new Dump(data).run();
    }

    private Song run() {
        String format = ascii(4);
        if (format.equals("YM3!") || format.equals("YM3b")) {
            return ym3(format);
        }
        if (!format.equals("YM6!") && !format.equals("YM5!")) {
            throw new Unreadable("not a YM3!, YM3b, YM5! or YM6! dump: it opens with \""
                    + format + "\"");
        }
        if (!ascii(8).equals("LeOnArD!")) {
            throw new Unreadable("the check string after " + format + " is not there");
        }
        long frames = u32();
        long attributes = u32();
        int digidrums = u16();
        u32();                                      // the master clock, which no one reads
        int playerHz = u16();
        long loopFrame = u32();
        skip(u16(), "the extra data");
        byte[][] drums = new byte[digidrums][];
        for (int i = 0; i < digidrums; i++) {
            long size = u32();
            if (size < 0 || size > data.length - at) {
                throw new Unreadable("digidrum " + i + " declares " + size + " bytes and the"
                        + " file is shorter than that");
            }
            drums[i] = new byte[(int) size];
            System.arraycopy(data, at, drums[i], 0, (int) size);
            at += size;
        }
        String name = string();
        String author = string();
        String comment = string().replace("\r\n", "\n").replace('\r', '\n');
        if (frames <= 0 || frames > Tunes.MOST_ROWS) {
            throw new Unreadable("a frame count of " + frames);
        }
        if (playerHz <= 0) {
            throw new Unreadable("a player frequency of " + playerHz + " Hz");
        }
        int count = (int) frames;
        byte[][] registers = (attributes & 1) != 0 ? vectors(count) : records(count);
        return new Song(format, count, playerHz, loopFrame, attributes, drums, name, author,
                comment, registers);
    }

    /** The registers a YM3 dump has, R0 to R13. R14 and R15, where this
     *  format files an effect's count, are outside YM3, and the rate it
     *  leaves unsaid is 50 Hz. */
    private static final int YM3_REGISTERS = 14;
    private static final int YM3_HZ = 50;

    /**
     * A YM3 dump: the four bytes of the format, then fourteen vectors of one
     * register each, R0 to R13, and under YM3b a long after them, the frame
     * the dump repeats to. The frame count is the vectors' length, the name
     * and the author are empty, the sample count is 0, and R14 and R15 are
     * zero, so every slot of every frame is off (4.2).
     */
    private Song ym3(String format) {
        int trailing = format.equals("YM3b") ? 4 : 0;
        int rest = data.length - at - trailing;
        if (rest <= 0 || rest % YM3_REGISTERS != 0) {
            throw new Unreadable("the frames of a " + format + " dump are "
                    + Math.max(rest, 0) + " bytes, and a frame is " + YM3_REGISTERS
                    + " bytes");
        }
        int frames = rest / YM3_REGISTERS;
        if (frames > Tunes.MOST_ROWS) {
            throw new Unreadable("a frame count of " + frames);
        }
        byte[][] registers = new byte[Song.REGISTERS][];
        for (int r = 0; r < Song.REGISTERS; r++) {
            registers[r] = new byte[frames];
            if (r < YM3_REGISTERS) {
                System.arraycopy(data, at, registers[r], 0, frames);
                at += frames;
            }
        }
        long loopFrame = trailing > 0 ? u32() : 0;
        return new Song(format, frames, YM3_HZ, loopFrame, 1, new byte[0][], "", "", "",
                registers);   // attribute bit 0: the frames are vectors
    }

    /** Sixteen vectors of one register each. */
    private byte[][] vectors(int frames) {
        need((long) frames * Song.REGISTERS, "the frames");
        byte[][] registers = new byte[Song.REGISTERS][];
        for (int r = 0; r < Song.REGISTERS; r++) {
            registers[r] = new byte[frames];
            System.arraycopy(data, at, registers[r], 0, frames);
            at += frames;
        }
        return registers;
    }

    /** One record of sixteen bytes a frame. */
    private byte[][] records(int frames) {
        need((long) frames * Song.REGISTERS, "the frames");
        byte[][] registers = new byte[Song.REGISTERS][frames];
        for (int frame = 0; frame < frames; frame++) {
            for (int r = 0; r < Song.REGISTERS; r++) {
                registers[r][frame] = data[at++];
            }
        }
        return registers;
    }

    private void need(long bytes, String what) {
        if (bytes > data.length - at) {
            throw new Unreadable(what + " declares " + bytes + " bytes and "
                    + (data.length - at) + " are left");
        }
    }

    private void skip(int bytes, String what) {
        if (bytes < 0) {
            throw new Unreadable("a size of " + bytes + " for " + what);
        }
        need(bytes, what);
        at += bytes;
    }

    private String ascii(int bytes) {
        need(bytes, "a header field");
        String text = new String(data, at, bytes, StandardCharsets.US_ASCII);
        at += bytes;
        return text;
    }

    private String string() {
        int end = at;
        while (end < data.length && data[end] != 0) {
            end++;
        }
        if (end == data.length) {
            throw new Unreadable("a header string with no zero after it");
        }
        String text = new String(data, at, end - at, StandardCharsets.ISO_8859_1);
        at = end + 1;
        return text;
    }

    private int u16() {
        need(2, "a header field");
        return ((data[at++] & 0xFF) << 8) | (data[at++] & 0xFF);
    }

    private long u32() {
        return ((long) u16() << 16) | u16();
    }
}
