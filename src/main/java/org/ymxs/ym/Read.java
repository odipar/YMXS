package org.ymxs.ym;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.ymxs.Chip;
import org.ymxs.Tunes;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Tune;

/**
 * A dump read into a {@link Tune}: one row a frame, and a source for each
 * distinct sound the dump's effect slots produce.
 *
 * <p>A dump contains every register of every frame, so a row here sets a
 * register where the dump's value changed. A register an effect is running
 * on belongs to that effect, and no row sets it before the row that stops
 * it, as rule 1 of SPEC.md 6 requires.
 *
 * <p>The two slots run on Timers A and D. A slot sounding a square wave
 * becomes a source of a level and a silence; one restarting the envelope,
 * a source of the shape; one playing a recording, a source of the sample's
 * levels and a closing row at mid-scale. A recording owns the voice's
 * volume for its duration at its rate, and silences that voice's tone and
 * noise meanwhile.
 *
 * <p>A recording on a voice excludes a square wave on it: the dump's
 * player runs one effect a voice, and the recording is that effect.
 *
 * <p>The row a tune repeats to sets every register except those an effect
 * is running on, and sets every effect that ran up to it or runs into the
 * wrap, so the wrap resumes from the chip as the rows left it.
 */
public final class Read {

    /** The bits that fit each register. A dump uses the rest for its
     *  flags. */
    private static final int[] FITS = {0xFF, 0x0F, 0xFF, 0x0F, 0xFF, 0x0F, 0x1F, 0x3F,
                                       0x1F, 0x1F, 0x1F, 0xFF, 0xFF, 0x0F};

    /** The level a recording's last row leaves its register at: mid-scale,
     *  so the frame's write that sets the register back does not click. */
    private static final int PARK = 13;

    /** The timer each of the dump's two slots runs on. */
    private static final Timer[] TIMER_OF = {Timer.A, Timer.D};

    /**
     * The counts a reading produces, beside the tune (ym.md 9).
     *
     * @param unsupported the slots of a sinus, a kind this does not read
     * @param missing the slots of a sample outside the dump
     * @param preempted the frames a recording kept a square wave off its
     *        voice
     * @param cutAtRepeat the recordings cut at the row the tune repeats to
     */
    public record Said(int unsupported, int missing, int preempted, int cutAtRepeat) {

        /** The slots this does not read, of either count. */
        public int dropped() {
            return unsupported + missing;
        }
    }

    private final Dump.Song song;
    private final int repeat;
    // the sources of the tune in first-start order, a start selecting one
    // by its place in this list plus 1 (SPEC.md 1.9)
    private final List<Source> started = new ArrayList<>();
    private final Map<Integer, Source> known = new LinkedHashMap<>();
    private final byte[][] samples;
    private int unsupported;
    private int missing;
    private int preempted;
    private int cutAtRepeat;

    private Read(Dump.Song song, int repeat) {
        this.song = song;
        this.repeat = repeat;
        boolean fourBit = (song.attributes() & Dump.Song.DRUMS_ARE_4_BIT) != 0;
        samples = new byte[song.drums().length][];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = new byte[song.drums()[i].length];
            for (int j = 0; j < samples[i].length; j++) {
                samples[i][j] = (byte) (fourBit ? song.drums()[i][j] & 15
                        : (song.drums()[i][j] & 0xFF) >> 4);
            }
        }
    }

    /** The tune in {@code song}, repeating to the frame the dump marks.
     *  {@code writer} becomes the tune's writer field. */
    public static Tune of(Dump.Song song, String writer) {
        return of(song, writer, OptionalInt.of(row(song))).tune();
    }

    /** The row a dump repeats to: its loop frame, or 0 where that is past
     *  the last row (ym.md 8.3). */
    public static int row(Dump.Song song) {
        long loop = song.loopFrame();
        return loop >= 0 && loop < song.frames() ? (int) loop : 0;
    }

    /**
     * The same, for a caller that fixes the row to repeat to, with the
     * counts of the reading beside the tune. A tune that repeats to no row
     * plays once.
     *
     * @throws IllegalArgumentException where the row is outside the dump
     *         (ym.md 8.2)
     */
    public static Reading of(Dump.Song song, String writer, OptionalInt repeat) {
        if (repeat.isPresent()
                && (repeat.getAsInt() < 0 || repeat.getAsInt() >= song.frames())) {
            throw new IllegalArgumentException("row " + repeat.getAsInt()
                    + " is outside the dump, whose rows are 0 to " + (song.frames() - 1));
        }
        Read read = new Read(song, repeat.orElse(song.frames()));
        List<Map<Register, Integer>> registers = new ArrayList<>();
        List<Map<Timer, Operation>> operations = new ArrayList<>();
        read.run(registers, operations);
        List<Row> rows = new ArrayList<>();
        for (int f = 0; f < song.frames(); f++) {
            rows.add(new Row(registers.get(f), operations.get(f), Set.of(), Map.of(), Set.of(), Set.of()));
        }
        // Each operation sets only the fields its timer keeps otherwise
        // (SPEC.md 1.7).
        Tune tune = Tunes.lean(new Tune(song.name(), song.author(), writer, song.playerHz(),
                List.copyOf(read.started), List.of(), new Table<>(rows, repeat), "",
                song.comment()));
        return new Reading(tune, new Said(read.unsupported, read.missing, read.preempted,
                read.cutAtRepeat));
    }

    /** A tune, and the counts of the reading. */
    public record Reading(Tune tune, Said said) { }

    private void run(List<Map<Register, Integer>> registers, List<Map<Timer, Operation>> operations) {
        int frames = song.frames();
        int[] wrote = new int[14];
        Arrays.fill(wrote, -1);
        Slot[] running = {Slot.EMPTY, Slot.EMPTY};
        @Nullable Source[] runs = new Source[2];
        Prescaler[] prescalerNow = {Prescaler.BY_4, Prescaler.BY_4};
        int[] countNow = {0, 0};
        int[] drumEnd = {-1, -1};
        boolean[] stopAtRepeat = {false, false};
        int[] lastKind = {Slot.NONE, Slot.NONE};
        @Nullable Register[] lastTarget = new Register[2];
        for (int f = 0; f < frames; f++) {
            boolean keyframe = f == repeat;
            if (keyframe) {
                Arrays.fill(wrote, -1);
                Arrays.fill(lastKind, Slot.NONE);
                Arrays.fill(lastTarget, null);
                for (int i = 0; i < 2; i++) {
                    stopAtRepeat[i] = running[i].on();
                }
            }
            int[] reg = registers(f);
            Slot[] slot = Slot.of(song, f).clone();
            @Nullable Source[] source = new Source[2];
            // The recordings first: one keeps a square wave off its voice.
            for (int i = 0; i < 2; i++) {
                if (slot[i].on() && slot[i].kind() == Slot.RECORDING) {
                    source[i] = source(slot[i]);
                    if (source[i] == null) {
                        slot[i] = Slot.EMPTY;
                    }
                }
            }
            for (int i = 0; i < 2; i++) {
                if (!slot[i].on() || slot[i].kind() == Slot.RECORDING) {
                    continue;
                }
                int other = 1 - i;
                boolean drumStarts = slot[other].on() && slot[other].kind() == Slot.RECORDING
                        && slot[other].voice() == slot[i].voice();
                boolean replaced = slot[other].on() && !drumStarts;
                boolean drumRuns = running[other].kind() == Slot.RECORDING
                        && running[other].voice() == slot[i].voice() && f < drumEnd[other]
                        && !keyframe && !replaced;
                if (slot[i].kind() == Slot.SQUARE && (drumRuns || drumStarts)) {
                    slot[i] = Slot.EMPTY;
                    preempted++;
                    continue;
                }
                source[i] = source(slot[i]);
                if (source[i] == null) {
                    slot[i] = Slot.EMPTY;
                }
            }
            Map<Timer, Operation> here = new EnumMap<>(Timer.class);
            int owned = 0;
            for (int i = 0; i < 2; i++) {
                boolean drum = running[i].kind() == Slot.RECORDING;
                if (!slot[i].on()) {
                    if (keyframe && drum && f < drumEnd[i]) {
                        cutAtRepeat++;
                    }
                    if (drum && f < drumEnd[i] && !keyframe) {
                        // the recording plays on: the dump marks only its start
                    } else if (running[i].on() || keyframe) {
                        here.put(TIMER_OF[i], Tunes.STOP);
                        running[i] = Slot.EMPTY;
                        runs[i] = null;
                    }
                } else {
                    Source sounds = java.util.Objects.requireNonNull(source[i]);
                    boolean starting = keyframe || slot[i].kind() == Slot.RECORDING
                            || running[i].kind() != slot[i].kind()
                            || running[i].target() != slot[i].target()
                            || runs[i] != sounds;
                    if (starting) {
                        // A stopped timer begins a whole period either way,
                        // and a running one loads the new count at its next
                        // zero, so the timer's reset is set where the
                        // timer is stopped. A square wave replacing a square
                        // wave on the same register has the row count of the
                        // one before it, so the place remains and the wave
                        // keeps its phase.
                        boolean stopped = keyframe || !running[i].on()
                                || running[i].kind() == Slot.RECORDING && f >= drumEnd[i];
                        boolean unmoved = !keyframe && slot[i].kind() == Slot.SQUARE
                                && lastKind[i] == Slot.SQUARE
                                && lastTarget[i] == slot[i].target();
                        if (!started.contains(sounds)) {
                            started.add(sounds);
                        }
                        here.put(TIMER_OF[i], Tunes.starting(started.indexOf(sounds) + 1,
                                Tunes.setting(slot[i].target()), slot[i].prescaler(),
                                slot[i].count(), stopped, !unmoved, false, Map.of(),
                                Tunes.whole(sounds)));
                        running[i] = slot[i];
                        runs[i] = sounds;
                        lastKind[i] = slot[i].kind();
                        lastTarget[i] = slot[i].target();
                        if (slot[i].kind() == Slot.RECORDING) {
                            drumEnd[i] = f + Chip.frames(Tunes.size(sounds),
                                    slot[i].prescaler(), slot[i].count(), song.playerHz());
                        }
                    } else if (slot[i].prescaler() != prescalerNow[i]
                            || slot[i].count() != countNow[i]) {
                        here.put(TIMER_OF[i], Tunes.retune(slot[i].prescaler(),
                                slot[i].count(), false, false));
                    }
                    prescalerNow[i] = slot[i].prescaler();
                    countNow[i] = slot[i].count();
                }
                if (running[i].kind() == Slot.SQUARE
                        || running[i].kind() == Slot.RECORDING) {
                    owned |= 1 << Chip.number(running[i].target());
                }
                if (running[i].kind() == Slot.RECORDING) {
                    reg[7] |= 0x09 << running[i].voice();
                }
            }
            Map<Register, Integer> sets = new EnumMap<>(Register.class);
            for (int c = 0; c < 13; c++) {
                if ((owned & 1 << c) != 0) {
                    wrote[c] = -1;                   // the effect's register, and no row's
                } else if (reg[c] != wrote[c]) {
                    sets.put(Chip.register(c), reg[c]);
                    wrote[c] = reg[c];
                }
            }
            if (reg[13] >= 0) {
                sets.put(Register.R13, reg[13]);    // a write to it restarts the envelope
            }
            registers.add(sets);
            operations.add(here);
        }
        // The row the tune repeats to stops an effect that ran up to it
        // or runs into the wrap. One that did neither is left alone.
        if (repeat < frames) {
            for (int i = 0; i < 2; i++) {
                if (operations.get(repeat).get(TIMER_OF[i]) instanceof Stop
                        && !stopAtRepeat[i] && !running[i].on()) {
                    operations.get(repeat).remove(TIMER_OF[i]);
                }
            }
        }
    }

    /** R0 to R13 of one frame with the dump's flag bits off, and -1 for
     *  R13 where the dump does not write it. */
    private int[] registers(int frame) {
        byte[][] r = song.registers();
        int[] out = new int[14];
        for (int i = 0; i < 14; i++) {
            out[i] = r[i][frame] & FITS[i];
        }
        if ((r[13][frame] & 0xFF) == 0xFF) {
            out[13] = -1;
        }
        return out;
    }

    /** The source a slot sounds, built on first use, or null where the
     *  dump marks a sound this does not read. */
    private @Nullable Source source(Slot slot) {
        int data = slot.kind() == Slot.RECORDING ? slot.data() & 31 : slot.data() & 15;
        if (slot.kind() == Slot.SINUS) {
            unsupported++;
            return null;
        }
        if (slot.kind() == Slot.RECORDING && data >= samples.length) {
            missing++;
            return null;
        }
        int key = slot.kind() << 8 | data;
        Source found = known.get(key);
        if (found != null) {
            return found;
        }
        Source built = build(slot.kind(), data);
        known.put(key, built);
        return built;
    }

    private Source build(int kind, int data) {
        switch (kind) {
            case Slot.SQUARE:
                // The level then the silence. The row that starts the
                // wave sets no level, so the voice keeps the value the
                // last row set for one timer period, and the first tick
                // opens the loud half.
                return Tunes.repeating("square " + data, List.of(data, 0), 0);
            case Slot.BUZZER:
                return Tunes.repeating("buzzer " + data, List.of(data), 0);
            default:
                List<Integer> rows = new ArrayList<>();
                for (byte one : samples[data]) {
                    rows.add((int) one);
                }
                rows.add(PARK);
                return Tunes.once("recording " + data, rows);
        }
    }

}
