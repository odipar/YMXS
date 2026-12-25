package org.ymxs.ym;

import java.nio.charset.StandardCharsets;
import org.ymxs.Tunes;

/**
 * Reads a register dump, YM3!, YM3b, YM5! or YM6!, as it is in the file
 * (doc/ym.md 2).
 *
 * <p>A YM5 or YM6 dump has a header, extra data, digidrum samples, three
 * strings and then the frames. The frames are stored by register or by frame,
 * and in both cases the result is by register. A YM3 dump has only the
 * frames, by register. In YM3b the loop frame follows them.
 *
 * <p>Most dumps come in an archive, which {@link Lha} unpacks first.
 */
public final class Dump {

    /** A dump. {@code registers[r][frame]} is register r, all 16 of them: the
     *  two I/O ports have the timer counts of the effects.
     *
     *  @param format YM3!, YM3b, YM5! or YM6!
     *  @param frames the number of frames
     *  @param clock the master clock of the sound chip in Hz
     *  @param playerHz the frames a second
     *  @param loopFrame the frame to repeat to
     *  @param attributes the flags of the header
     *  @param drums the digidrum samples, as stored
     *  @param name the name of the tune
     *  @param author the author of the tune
     *  @param comment the comment, with a line feed at the end of each line
     *  @param registers the values of each register, one a frame */
    public record Song(String format, int frames, long clock, int playerHz,
                       long loopFrame, long attributes, byte[][] drums, String name,
                       String author, String comment, byte[][] registers) {

        /** The master clock of the sound chip in an ST, in Hz. */
        public static final long CLOCK = 2_000_000;

        /** A song with an empty comment, for the clock of an ST. */
        public Song(String format, int frames, int playerHz, long loopFrame,
                    long attributes, byte[][] drums, String name, String author,
                    byte[][] registers) {
            this(format, frames, CLOCK, playerHz, loopFrame, attributes, drums, name,
                    author, "", registers);
        }

        /** The registers of a frame, R0 to R15. */
        public static final int REGISTERS = 16;

        /** Attribute bit 2: a sample has its level in the low four bits of a
         *  byte. */
        public static final int DRUMS_ARE_4_BIT = 4;
    }

    /** The error of a dump that cannot be read. */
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

    /** The dump in {@code data}, or in the archive in it.
     *
     *  @throws Unreadable where it is not a dump of these four formats, or is
     *      damaged */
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
        long clock = u32();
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
        return new Song(format, count, clock, playerHz, loopFrame, attributes, drums, name,
                author, comment, registers);
    }

    /** The registers in a frame of a YM3 dump, R0 to R13. */
    private static final int YM3_REGISTERS = 14;
    private static final int YM3_HZ = 50;

    /**
     * Reads a YM3 dump (ym.md 2.6). Its effect slots are off in every frame,
     * because R14 and R15 are 0. The rate is 50 Hz, and the name and author
     * are empty.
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
        long loopFrame = 0;
        if (trailing > 0) {   // least significant byte first (ym.md 1.1)
            loopFrame = Integer.toUnsignedLong(Integer.reverseBytes((int) u32()));
        }
        return new Song(format, frames, Song.CLOCK, YM3_HZ, loopFrame,
                1, new byte[0][], "", "", "", registers);   // bit 0: stored by register
    }

    /** Reads frames that are stored by register. */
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

    /** Reads frames that are stored by frame, 16 bytes each. */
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
