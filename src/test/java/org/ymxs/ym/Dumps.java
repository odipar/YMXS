package org.ymxs.ym;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A YM6 dump written here, so that a frame's bytes are in the test
 * rather than in a file.
 *
 * <p>A dump files its two effect slots in the bits the chip leaves unused:
 * slot 0's kind and voice in R1's top four, its prescaler in R6's top
 * three and its count in R14; slot 1's in R3, R8 and R15. {@link #slot0}
 * and {@link #slot1} write those.
 */
public final class Dumps {

    private final byte[][] frames;
    private final List<byte[]> samples;
    private final int loop;
    private String title = "a tune";
    private String composer = "a composer";

    /**
     * Twelve frames of a square on voice A, slot 0 at divisor 4: count 100
     * at frames 2 and 3, none at 4, count 100 at 5 and 6, 120 at 7 to 9,
     * 130 at 10 and 11. Read repeating to row 8, it starts the square at
     * rows 2, 5 and 8, stops it at 4 and bends it at 7 and 10.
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

    /** A dump of {@code frames} frames of zeros that repeats to frame
     *  {@code loop}, an unsigned number of 32 bits. */
    public static Dumps looping(int frames, int loop) {
        return new Dumps(frames, loop, List.of());
    }

    /** Four frames with three slots the importer does not read: a sinus at
     *  frames 0 and 1, and sample 5 of a dump of no sample at frame 2. */
    public static Dumps unread(int loop) {
        return looping(4, loop).slot0(0, 3, 0, 1, 100).slot0(1, 3, 0, 1, 100)
                .set(2, 9, 5).slot1(2, 2, 1, 1, 100);
    }

    /** This dump under these two texts. */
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
            one[13] = (byte) 0xFF;              // R13 unwritten
        }
    }

    Dumps set(int frame, int register, int value) {
        frames[frame][register] = (byte) value;
        return this;
    }

    /** Slot 0: a kind and a voice in R1, a prescaler in R6, a count in
     *  R14. Kind 1 is a square wave, 2 a recording, 4 a buzzer. */
    Dumps slot0(int frame, int kind, int voice, int select, int count) {
        set(frame, 1, (kind - 1) << 6 | (voice + 1) << 4 | frames[frame][1] & 0x0F);
        set(frame, 6, select << 5 | frames[frame][6] & 0x1F);
        return set(frame, 14, count);
    }

    /** Slot 1: the same in R3, R8 and R15. */
    Dumps slot1(int frame, int kind, int voice, int select, int count) {
        set(frame, 3, (kind - 1) << 6 | (voice + 1) << 4 | frames[frame][3] & 0x0F);
        set(frame, 8, select << 5 | frames[frame][8] & 0x1F);
        return set(frame, 15, count);
    }

    public byte[] bytes() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("YM6!LeOnArD!".getBytes(StandardCharsets.US_ASCII));
        long32(out, frames.length);
        long32(out, 0);                          // one record a frame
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
