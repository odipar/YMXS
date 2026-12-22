package org.ymxs.ym;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Builds a YM6 dump, so that a test shows what is in each frame.
 *
 * <p>The two effect slots of a frame are in bits that the chip does not use.
 * Slot 0 has its kind and voice in the top four bits of R1, its prescaler in
 * the top three of R6 and its count in R14. Slot 1 uses R3, R8 and R15.
 * {@link #slot0} and {@link #slot1} write them.
 */
public final class Dumps {

    private final byte[][] frames;
    private final List<byte[]> samples;
    private final int loop;
    private String title = "a tune";
    private String composer = "a composer";

    /**
     * Twelve frames with a square wave on voice A, in slot 0 with divisor 4.
     * The count is 100 at frames 2 and 3, 100 at 5 and 6, 120 at 7 to 9, and
     * 130 at 10 and 11. At frame 4 the slot is off. With a repeat to row 8
     * the tune starts the square at rows 2, 5 and 8, stops it at 4, and
     * changes the count at 7 and 10.
     */
    public static Dumps lean() {
        Dumps dumped = new Dumps(12, 0, List.of());
        for (int f : new int[] {2, 3, 5, 6}) {
            dumped.set(f, 8, 12).slot0(f, 1, 0, 1, 100);
        }
        for (int f = 7; f <= 9; f++) {
            dumped.set(f, 8, 12).slot0(f, 1, 0, 1, 120);
        }
        for (int f = 10; f <= 11; f++) {
            dumped.set(f, 8, 12).slot0(f, 1, 0, 1, 130);
        }
        return dumped;
    }

    /** A dump of {@code frames} frames of zeros. {@code loop} is its loop
     *  frame, an unsigned number of 32 bits. */
    public static Dumps looping(int frames, int loop) {
        return new Dumps(frames, loop, List.of());
    }

    /** Four frames with three slots that the importer drops: a sinus at
     *  frames 0 and 1, and at frame 2 sample 5, which the dump does not have.
     */
    public static Dumps unread(int loop) {
        return looping(4, loop).slot0(0, 3, 0, 1, 100).slot0(1, 3, 0, 1, 100)
                .set(2, 9, 5).slot1(2, 2, 1, 1, 100);
    }

    /** This dump with another title and composer. */
    public Dumps named(String title, String composer) {
        this.title = title;
        this.composer = composer;
        return this;
    }

    Dumps(int frames, int loop, List<byte[]> samples) {
        this.frames = new byte[frames][16];
        this.loop = loop;
        this.samples = samples;
        for (byte[] one : this.frames) {
            one[13] = (byte) 0xFF;              // the frame does not write R13
        }
    }

    Dumps set(int frame, int register, int value) {
        frames[frame][register] = (byte) value;
        return this;
    }

    /** Sets slot 0: the kind and voice in R1, the prescaler in R6 and the
     *  count in R14. Kind 1 is a square wave, 2 a recording and 4 a buzzer.
     */
    Dumps slot0(int frame, int kind, int voice, int select, int count) {
        set(frame, 1, (kind - 1) << 6 | (voice + 1) << 4 | frames[frame][1] & 0x0F);
        set(frame, 6, select << 5 | frames[frame][6] & 0x1F);
        return set(frame, 14, count);
    }

    /** Sets slot 1 in the same way, in R3, R8 and R15. */
    Dumps slot1(int frame, int kind, int voice, int select, int count) {
        set(frame, 3, (kind - 1) << 6 | (voice + 1) << 4 | frames[frame][3] & 0x0F);
        set(frame, 8, select << 5 | frames[frame][8] & 0x1F);
        return set(frame, 15, count);
    }

    public byte[] bytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("YM6!LeOnArD!".getBytes(StandardCharsets.US_ASCII));
        long32(out, frames.length);
        long32(out, 0);                          // the frames are stored by frame
        word(out, samples.size());
        long32(out, 2000000);
        word(out, 50);
        long32(out, loop);
        word(out, 0);
        for (byte[] one : samples) {
            long32(out, one.length);
            out.writeBytes(one);
        }
        text(out, title);
        text(out, composer);
        text(out, "");
        for (byte[] one : frames) {
            out.writeBytes(one);
        }
        out.writeBytes("End!".getBytes(StandardCharsets.US_ASCII));
        return out.toByteArray();
    }

    private static void word(ByteArrayOutputStream out, int value) {
        out.write(value >> 8);
        out.write(value);
    }

    private static void long32(ByteArrayOutputStream out, long value) {
        word(out, (int) (value >> 16));
        word(out, (int) value);
    }

    private static void text(ByteArrayOutputStream out, String said) {
        out.writeBytes(said.getBytes(StandardCharsets.ISO_8859_1));
        out.write(0);
    }
    }
