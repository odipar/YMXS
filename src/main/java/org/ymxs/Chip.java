package org.ymxs;

import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Voice;

/**
 * The figures of the YM2149 and the MC68901.
 *
 * <p>The functions match on every case of their argument, so a new register
 * or prescaler in {@link YMXS} does not compile until it is read here.
 */
public final class Chip {

    /** The clock of the MC68901 timers, in Hz. */
    public static final int CLOCK = 2457600;

    /** The largest count of a timer. Its data register is a byte, and 0 is a
     *  count too. */
    public static final int MOST_COUNT = 255;

    /** A count of 0 counts 256 clock steps, since a timer counts down through
     *  zero. */
    public static final int ZERO_COUNTS = 256;

    /** The clock steps of {@code count}: {@link #ZERO_COUNTS} for 0, and
     *  otherwise the count itself. */
    public static int ticks(int count) {
        return count == 0 ? ZERO_COUNTS : count;
    }

    /** The clock of the 68000 in an Atari ST, in Hz, rounded. */
    public static final int CPU_CLOCK = 8_000_000;

    /** The cycles to enter an interrupt and to leave it, 44 and 20 in the
     *  manual. The code of the handler comes on top. */
    public static final int TICK_CYCLES = 64;

    /** The number of ticks a second at which the 68000 only enters and leaves
     *  interrupts, and has no cycle left for a handler or the frame. The real
     *  limit of a player is lower, and is measured with that player. */
    public static final int MOST_TICKS = CPU_CLOCK / TICK_CYCLES;

    private Chip() {
    }

    /** The largest value of {@code register}. The smallest is 0.
     *
     *  <ul>
     *  <li>A tone period and the envelope period are in two registers, one
     *      with the low bits and one with the high bits.
     *  <li>A volume has 5 bits: 4 for the level, and 1 that selects the
     *      envelope generator.
     *  <li>R7 has 6 bits. Its bits 7 and 6 are the directions of the I/O
     *      ports, which belong to the host.
     *  </ul> */
    public static int most(Register register) {
        return switch (register) {
            case R0, R2, R4, R11, R12 -> 255;
            case R1, R3, R5, R13 -> 15;
            case R6, R8, R9, R10 -> 31;
            case R7 -> 63;
        };
    }

    /** The range of {@code register}, as text for a message. */
    public static String reaches(Register register) {
        return switch (register) {
            case R0, R1 -> "voice A's tone period";
            case R2, R3 -> "voice B's tone period";
            case R4, R5 -> "voice C's tone period";
            case R6 -> "the noise period";
            case R7 -> "mixing";
            case R8 -> "voice A's volume";
            case R9 -> "voice B's volume";
            case R10 -> "voice C's volume";
            case R11, R12 -> "the envelope period";
            case R13 -> "the envelope shape";
        };
    }

    /** The register with the low bits of a tone period: R0, R2 or R4. */
    public static Register fine(Voice voice) {
        return register(2 * voice.ordinal());
    }

    /** The register with the high bits of a tone period: R1, R3 or R5. */
    public static Register coarse(Voice voice) {
        return register(2 * voice.ordinal() + 1);
    }

    /** The volume register of a voice: R8, R9 or R10. */
    public static Register volume(Voice voice) {
        return register(8 + voice.ordinal());
    }

    /** The number of a register, 0 to 13. */
    public static int number(Register register) {
        return register.ordinal();
    }

    /** The register with number {@code at}.
     *
     *  @throws IllegalArgumentException where a tune has no such register */
    public static Register register(int at) {
        Register[] all = Register.values();
        if (at < 0 || at >= all.length) {
            throw new IllegalArgumentException("no register " + at
                    + ": a tune reaches R0 to R13");
        }
        return all[at];
    }

    /** The number that {@code prescaler} divides the clock by. */
    public static int divides(Prescaler prescaler) {
        return switch (prescaler) {
            case BY_4 -> 4;
            case BY_10 -> 10;
            case BY_16 -> 16;
            case BY_50 -> 50;
            case BY_64 -> 64;
            case BY_100 -> 100;
            case BY_200 -> 200;
        };
    }

    /** The prescaler that divides by {@code by}.
     *
     *  @throws IllegalArgumentException where the chip has no such prescaler
     */
    public static Prescaler prescaler(int by) {
        for (Prescaler one : Prescaler.values()) {
            if (divides(one) == by) {
                return one;
            }
        }
        throw new IllegalArgumentException("no prescaler divides by " + by
                + ": a timer's are 4, 10, 16, 50, 64, 100 and 200");
    }

    /** The rate of a timer, in ticks a second. */
    public static int rate(Prescaler prescaler, int count) {
        return CLOCK / (divides(prescaler) * ticks(count));
    }

    /** The largest estimate of {@link #frames}. */
    static final int MOST_FRAMES = 1 << 30;

    /**
     * The number of frames that a source of {@code rows} rows plays, in a
     * tune of {@code called} frames a second. It is rounded up, with a
     * sixteenth of a frame added because the start comes some time after the
     * beginning of its frame.
     *
     * <p>This is an estimate. A tune has the row on which a source starts,
     * but not the one on which it ends, so a warning that depends on this
     * figure is reported as an estimate too.
     *
     * <p>An estimate above {@link #MOST_FRAMES} is that number, which is
     * past the last row of every tune, so that the sum of a row and this
     * figure fits in 32 bits.
     */
    public static int frames(int rows, Prescaler prescaler, int count, int called) {
        long row = (long) divides(prescaler) * ticks(count) * called;
        if (rows > (long) MOST_FRAMES * CLOCK / row) {
            return MOST_FRAMES;
        }
        long scaled = rows * row + CLOCK / 16;
        return (int) Math.min(MOST_FRAMES, (scaled + CLOCK - 1) / CLOCK);
    }
}
