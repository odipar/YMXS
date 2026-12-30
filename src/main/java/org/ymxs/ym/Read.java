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
import org.ymxs.YMXS.Metadata;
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
 * Converts a YM dump to a {@link Tune}, one row for each frame (doc/ym.md).
 *
 * <p>A dump has the value of every register in every frame. A row sets only
 * the registers whose value changed, and leaves out two kinds: a register that
 * an effect runs on, and the period of a tone or noise that is silent in that
 * frame (SPEC.md 6, rules 1 and 5).
 *
 * <p>Each frame has two effect slots, for Timers A and D. A slot becomes a
 * start, a change or a stop of its timer, with one of these sources.
 *
 * <ul>
 * <li>A square wave: its level, and then 0.
 * <li>A buzzer: the envelope shape, which restarts the envelope at each tick.
 * <li>A recording: the levels of a sample, and then a level in the middle.
 *     The tone and noise of its voice are muted while it plays. A square wave
 *     on the same voice is left out meanwhile.
 * </ul>
 *
 * <p>The repeat row sets the other registers again also where the value is the
 * same, and starts or stops the effects again, so that the loop sounds the
 * same each time.
 */
public final class Read {

    /** The bits that fit each register. In a dump the other bits are for the
     *  effects. */
    private static final int[] FITS = {0xFF, 0x0F, 0xFF, 0x0F, 0xFF, 0x0F, 0x1F, 0x3F,
                                       0x1F, 0x1F, 0x1F, 0xFF, 0xFF, 0x0F};

    /** The last level of a recording. It is near the middle of the range, so
     *  that the next write of the volume does not click. */
    private static final int PARK = 13;

    /** The smallest byte of linear sound for each level from 1 to 15 (ym.md
     *  2.2). */
    private static final int[] LIMITS = {1, 3, 4, 5, 7, 10, 14, 20, 28, 39, 55, 77, 109, 154, 218};

    /** The level of each byte of linear sound: the number of limits that are
     *  at most the byte. */
    private static final byte[] LEVELS = levels();

    /** The timer of each slot. */
    private static final Timer[] TIMER_OF = {Timer.A, Timer.D};

    /**
     * The counts for the report of the tool (ym.md 9).
     *
     * @param unsupported the slots with a sinus, which this importer does not
     *     support
     * @param missing the slots with a sample that the dump does not have
     * @param preempted the frames in which a recording kept a square wave off
     *     its voice
     * @param cutAtRepeat the recordings that stop at the repeat row
     */
    public record Said(int unsupported, int missing, int preempted, int cutAtRepeat) {

        /** The dropped slots of both kinds. */
        public int dropped() {
            return unsupported + missing;
        }
    }

    private final Dump.Song song;
    private final int repeat;
    // the sources in the order of their first start; the number of a source
    // is its place here plus 1 (SPEC.md 1.9)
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
                byte one = song.drums()[i][j];
                samples[i][j] = fourBit ? (byte) (one & 15) : LEVELS[one & 0xFF];
            }
        }
    }

    private static byte[] levels() {
        byte[] out = new byte[256];
        for (int limit : LIMITS) {
            for (int value = limit; value < out.length; value++) {
                out[value]++;
            }
        }
        return out;
    }

    /** The tune of {@code song}, which repeats to the loop frame of the dump.
     *  {@code writer} is for the writer field. */
    public static Tune of(Dump.Song song, String writer) {
        return of(song, writer, OptionalInt.of(row(song))).tune();
    }

    /** The repeat row of a dump: its loop frame, or 0 where that is past the
     *  last row (ym.md 8.3). */
    public static int row(Dump.Song song) {
        long loop = song.loopFrame();
        return loop >= 0 && loop < song.frames() ? (int) loop : 0;
    }

    /**
     * The tune and its counts, with the repeat row that the caller selects.
     * An empty {@code repeat} is a tune that plays once.
     *
     * @throws IllegalArgumentException where the row is outside the dump
     *     (ym.md 8.2)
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
        // An operation leaves out the fields that its timer keeps (SPEC.md
        // 1.7).
        Tune tune = Tunes.lean(new Tune(new Metadata(song.name(), song.author(), writer, "",
                song.comment()), song.playerHz(),
                List.copyOf(read.started), List.of(), new Table<>(rows, repeat)));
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
            // Recordings first: one keeps a square wave off its voice. A sinus
            // is dropped here too, so that its slot is off below.
            for (int i = 0; i < 2; i++) {
                if (slot[i].on() && (slot[i].kind() == Slot.RECORDING
                        || slot[i].kind() == Slot.SINUS)) {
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
            // Of two effects on one register the second plays.
            if (slot[0].on() && slot[1].on() && slot[0].target() == slot[1].target()) {
                slot[0] = Slot.EMPTY;
                drumEnd[0] = Math.min(drumEnd[0], f);
            }
            // A recording that starts ends that of the other slot on its voice.
            for (int i = 0; i < 2; i++) {
                int other = 1 - i;
                if (slot[i].kind() == Slot.RECORDING && !slot[other].on()
                        && running[other].kind() == Slot.RECORDING
                        && running[other].voice() == slot[i].voice()) {
                    drumEnd[other] = Math.min(drumEnd[other], f);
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
                        // the recording plays on, since a dump marks only its
                        // start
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
                        // A stopped timer has to begin a full period, so its
                        // start sets timerReset. A running timer reads the
                        // new count at the end of its period.
                        //
                        // A square wave that replaces another on the same
                        // register goes on at the same source row, so that
                        // the wave has no jump.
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
            int silent = silent(reg, owned);
            Map<Register, Integer> sets = new EnumMap<>(Register.class);
            for (int c = 0; c < 13; c++) {
                if ((owned & 1 << c) != 0) {
                    wrote[c] = -1;                   // the effect owns the register
                } else if ((silent & 1 << c) == 0 && reg[c] != wrote[c]) {
                    sets.put(Chip.register(c), reg[c]);
                    wrote[c] = reg[c];
                }
            }
            if (reg[13] >= 0) {
                sets.put(Register.R13, reg[13]);    // restarts the envelope
            }
            registers.add(sets);
            operations.add(here);
        }
        // The repeat row has a stop for each slot that is off. It is removed
        // again where the slot was off both before that row and at the end of
        // the tune.
        if (repeat < frames) {
            for (int i = 0; i < 2; i++) {
                boolean stops = operations.get(repeat).get(TIMER_OF[i]) instanceof Stop;
                if (stops && running[i].kind() == Slot.RECORDING && drumEnd[i] > frames) {
                    cutAtRepeat++;
                }
                if (stops && !stopAtRepeat[i] && !running[i].on()) {
                    operations.get(repeat).remove(TIMER_OF[i]);
                }
            }
        }
    }

    /** The period registers of a frame that are silent, one bit for each
     *  register. A tone is silent where its bit in R7 is set, or where the
     *  volume is 0 and no effect runs on it. R6 is silent where the noise of
     *  all three voices is (SPEC.md 6, rule 5). */
    private static int silent(int[] reg, int owned) {
        int inputs = reg[7];                         // the bits of SPEC.md 2.4
        for (int v = 0; v < 3; v++) {
            if (reg[8 + v] == 0 && (owned & 1 << 8 + v) == 0) {
                inputs |= 0x09 << v;
            }
        }
        int out = (inputs & 0x38) == 0x38 ? 1 << 6 : 0;
        for (int v = 0; v < 3; v++) {
            if ((inputs & 1 << v) != 0) {
                out |= 3 << 2 * v;
            }
        }
        return out;
    }

    /** The registers R0 to R13 of one frame without the bits of the effects.
     *  R13 is -1 where the frame does not write it. */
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

    /** The source of a slot, or null for a slot that is dropped. A new source
     *  is added to the list. */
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
                // The level comes first. The row that starts the wave leaves
                // the volume as it is, so for one period the voice has its
                // old level, and then the first tick writes this one.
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
