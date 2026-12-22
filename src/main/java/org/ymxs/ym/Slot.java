package org.ymxs.ym;

import org.ymxs.Chip;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;

/**
 * One of the two effect slots of a frame (doc/ym.md 4).
 *
 * <p>In a YM6 dump bits 7 and 6 of the code have the kind of the effect. In a
 * YM5 dump the first slot is always a square wave and the second a recording.
 *
 * @param kind {@link #NONE}, {@link #SQUARE}, {@link #RECORDING},
 *     {@link #SINUS} or {@link #BUZZER}
 * @param voice the voice, 0 to 2
 * @param target the register that the ticks write
 * @param data a level, a sample number or an envelope shape, by kind
 * @param prescaler the prescaler of the timer
 * @param count the count of the timer
 */
public record Slot(int kind, int voice, Register target, int data, Prescaler prescaler,
                   int count) {

    /** The slot is off. */
    public static final int NONE = 0;

    /** A square wave on a volume register, known as a SID voice. */
    public static final int SQUARE = 1;

    /** A sample on a volume register, known as a digidrum. */
    public static final int RECORDING = 2;

    /** A sinus. This importer drops it: the original player does not play it
     *  either. */
    public static final int SINUS = 3;

    /** The envelope restarted at every tick, known as a sync buzzer. */
    public static final int BUZZER = 4;

    /** A slot that is off. */
    public static final Slot EMPTY = new Slot(NONE, 0, Register.R0, 0, Prescaler.BY_4, 1);

    /** The registers of each slot: its code, its prescaler and its count. */
    private static final int[][] FILED = {{1, 6, 14}, {3, 8, 15}};

    /** Whether the slot has an effect. */
    public boolean on() {
        return kind != NONE;
    }

    /** The two slots of a frame. */
    public static Slot[] of(Dump.Song song, int frame) {
        boolean ym6 = song.format().equals("YM6!");
        byte[][] r = song.registers();
        Slot[] out = new Slot[2];
        for (int slot = 0; slot < 2; slot++) {
            int code = r[FILED[slot][0]][frame] & 0xF0;
            int voice = ((code >> 4) & 3) - 1;
            int select = (r[FILED[slot][1]][frame] & 0xFF) >> 5;
            int count = r[FILED[slot][2]][frame] & 0xFF;
            if (voice < 0 || select == 0 || count == 0) {
                out[slot] = EMPTY;
                continue;
            }
            int kind = ym6 ? (code >> 6) + 1 : slot == 0 ? SQUARE : RECORDING;
            Register target = kind == BUZZER ? Register.R13 : Chip.register(8 + voice);
            out[slot] = new Slot(kind, voice, target, r[8 + voice][frame] & 0x1F,
                    Prescaler.values()[select - 1], count);
        }
        return out;
    }
}
