package org.ymxs;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The structure of a tune. doc/SPEC.md defines what a player does with it on
 * the YM2149 and the MC68901 of an Atari ST.
 *
 * <p>The types here are only data. The functions on them are elsewhere:
 * {@link Tunes} reads values from a tune, {@link Chip} has the figures of the
 * two chips, and {@link Check} checks the rules of a tune. They match on
 * every case of a sealed interface, so a new case does not compile until each
 * of them reads it.
 *
 * <p>The types do not depend on a file format. JSON (doc/json.md), CSV
 * (doc/csv.md) and the binary format of a player are encodings of them.
 */
public interface YMXS {

    /** Several tunes in one file. A player shows them as subtunes. */
    record Multi(List<Tune> tunes) { }

    /** One tune. A start selects one of the sources by number, and a mapping
     *  one of the transformations (SPEC.md 1.3, 1.9). The player reads one
     *  row of the table a frame, {@code rate} frames a second.
     *
     *  <p>The author made the tune and the composer wrote its music. The
     *  comments are lines of text, with a line feed between them. Each of the
     *  three can be empty.
     *
     *  <p>The two scales and the detunes are for the pitch targets, and most
     *  tunes have none (SPEC.md 3.10). */
    record Tune(String title, String composer, String writer, int rate,
                List<Source> sources, List<Transformation> transformations,
                Table<Row> table, String author, String comments,
                Optional<Scale> toneScale, Optional<Scale> buzzerScale,
                List<Detune> detunes) {

        /** A tune without scales and detunes. */
        public Tune(String title, String composer, String writer, int rate,
                    List<Source> sources, List<Transformation> transformations,
                    Table<Row> table, String author, String comments) {
            this(title, composer, writer, rate, sources, transformations, table,
                    author, comments, Optional.empty(), Optional.empty(), List.of());
        }

        /** A tune with an empty author and empty comments. */
        public Tune(String title, String composer, String writer, int rate,
                    List<Source> sources, List<Transformation> transformations,
                    Table<Row> table) {
            this(title, composer, writer, rate, sources, transformations, table, "", "");
        }
    }

    /** Rows, and the row to repeat to after the last one. The repeat is empty
     *  where the table plays once. The rows of a tune and those of a source
     *  are both such a table. A tune goes to its next row every frame, and a
     *  source every tick. */
    record Table<T>(List<T> rows, OptionalInt repeat) { }

    /** One row of a tune.
     *
     *  <ul>
     *  <li>{@code registers}: the registers the row sets. It leaves the
     *      others as they are.
     *  <li>{@code operations}: an operation for each timer the row changes.
     *      An effect on another timer keeps running.
     *  <li>{@code syncs}: the voices whose square wave the row restarts,
     *      before it writes their periods (SPEC.md 3.9).
     *  <li>{@code syncSteps}: the sync lengths it sets, 1 to 16 (3.9.1).
     *      Another voice keeps its length, which is 1 at the start of the
     *      tune (1.6).
     *  <li>{@code claims}, {@code restores}: the timers the tune claims from
     *      the host before this frame, and restores to it after the frame
     *      (4.7).
     *  </ul> */
    record Row(Map<Register, Integer> registers,
               Map<Timer, Operation> operations,
               Set<Voice> syncs, Map<Voice, Integer> syncSteps,
               Set<Timer> claims, Set<Timer> restores) { }

    /** A row changes the effect of one timer with one of these. An effect is
     *  a source that plays on a target, through a mapping and under a cut.
     *  The prescaler and count of its timer set the rate (SPEC.md 1.7). */
    sealed interface Operation permits Start, Change, Stop { }

    /**
     * Starts a source of the tune by its number, or copy from frame for
     * number 0. A timer remembers its target, prescaler, count, mapping, note
     * and detune, so a start can leave them out and use the values the timer
     * keeps. A start without a cut plays the whole source (SPEC.md 1.7).
     *
     * <p>A {@code deferred} start waits while an effect runs on the timer,
     * until that effect reaches the last row of its cut. It keeps the values
     * of its row, also where a {@link Change} comes in between (SPEC.md 3.5).
     */
    record Start(int source, Optional<Target> target, boolean deferred,
                 Change change) implements Operation { }

    /**
     * Changes the prescaler, the count, parts of the mapping, the cut, the
     * note or the detune. The new values are for the running effect, and the
     * timer keeps them for a later start. A field that is absent stays as it
     * is.
     *
     * <p>{@code mapping} has the number of a transformation for each
     * register, 0 for the identity. {@code note} is an entry of a scale and
     * {@code detune} the number of a detune of the tune, both for a pitch
     * target (SPEC.md 3.10). A mapping has two more parts for a pitch target:
     * {@code levelPart} for the level of a row and {@code shapePart} for its
     * shape (3.10.4). The two resets are those of a start (3.4).
     *
     * <p>To bend a note, change the count, or on a pitch target the note. To
     * start the source again at the same rate, set only {@code placeReset}.
     */
    record Change(Optional<Prescaler> prescaler, OptionalInt count,
                  Map<Register, Integer> mapping, Optional<Cut> cut,
                  OptionalInt note, OptionalInt detune,
                  OptionalInt levelPart, OptionalInt shapePart,
                  boolean timerReset, boolean placeReset)
            implements Operation {

        /** A change that leaves the level part and the shape part as they
         *  are. */
        public Change(Optional<Prescaler> prescaler, OptionalInt count,
                      Map<Register, Integer> mapping, Optional<Cut> cut,
                      OptionalInt note, OptionalInt detune,
                      boolean timerReset, boolean placeReset) {
            this(prescaler, count, mapping, cut, note, detune, OptionalInt.empty(),
                    OptionalInt.empty(), timerReset, placeReset);
        }

        /** A change that also leaves the note and the detune as they are. */
        public Change(Optional<Prescaler> prescaler, OptionalInt count,
                      Map<Register, Integer> mapping, Optional<Cut> cut,
                      boolean timerReset, boolean placeReset) {
            this(prescaler, count, mapping, cut, OptionalInt.empty(),
                    OptionalInt.empty(), timerReset, placeReset);
        }
    }

    /** Stops the timer and its effect. */
    record Stop() implements Operation { }

    /**
     * The rows of its source that an effect plays, {@code first} to
     * {@code last}, both included. A source that repeats goes from
     * {@code last} to its repeat row, or to {@code first} where the repeat
     * row is outside the cut. A source that plays once ends at {@code last}
     * (SPEC.md 3.7).
     */
    record Cut(int first, int last) { }

    /**
     * The registers that a tick writes, one, two or three. The source has one
     * value for each, and each value goes through the mapping of its register
     * (SPEC.md 3.1.1). A pitch target reads a level in place of a period, and
     * its mapping is the level part and the shape part (3.10.4).
     */
    sealed interface Target permits SetRegister, SetTone, SetNoise,
            SetEnvelope, SetVoice, SetBuzzer, PitchTone, PitchBuzzer { }

    /**
     * One register, any of R0 to R13.
     */
    record SetRegister(Register register) implements Target { }

    /** The tone period of a voice, fine and then coarse. With {@code sync}
     *  the writes also restart the square wave (SPEC.md 3.9). */
    record SetTone(Voice voice, boolean sync) implements Target { }

    /** The noise period and the volume of a voice. The three voices share one
     *  noise period, R6, so with two of these effects running the last tick
     *  decides it. */
    record SetNoise(Voice voice) implements Target { }

    /** The envelope period, fine then coarse. */
    record SetEnvelope() implements Target { }

    /**
     * The tone period and the volume of a voice. A transformation on the
     * volume alone scales a sample and leaves its pitch as it is. Bit 4 of
     * the volume selects the envelope generator. With {@code sync} the writes
     * also restart the square wave, before the volume is written (SPEC.md
     * 3.9).
     */
    record SetVoice(Voice voice, boolean sync) implements Target { }

    /** The envelope period and the envelope shape. Every write of the shape
     *  restarts the envelope. */
    record SetBuzzer() implements Target { }

    /** The tone period of a voice, which a tick reads in the tone scale. A
     *  row of the source has a level, 0 to 15, which goes through the level
     *  part. The entry of the scale is the note of the timer plus the entry
     *  of its detune for that level (SPEC.md 3.10). */
    record PitchTone(Voice voice) implements Target { }

    /** The envelope period, which a tick reads in the buzzer scale, and the
     *  envelope shape. A row of the source has a level and the shape, which
     *  goes through the shape part (SPEC.md 3.10). */
    record PitchBuzzer() implements Target { }

    /**
     * The values an effect writes, one row a tick. A row has one, two or
     * three values, one for each register of the target, and every row of a
     * source has the same number. A value goes through the mapping before it
     * is written (SPEC.md 3.2, 3.6).
     */
    record Source(String name, Table<List<Integer>> table) { }

    /**
     * A lookup table for source values: value k is written as
     * {@code entries.get(k)}. It has 1 to 256 entries of 0 to 255. With one a
     * tune can play a sample at another volume without a second copy of it
     * (SPEC.md 3.6). On a pitch target it maps a level to another level, or a
     * shape to another shape (3.10.4).
     */
    record Transformation(String name, List<Integer> entries) { }

    /**
     * A table of periods in equal steps of pitch, for the pitch targets
     * (SPEC.md 3.10). {@code period} is the period of entry 0 times 65,536.
     * An entry has a higher pitch than the one before it, and the one
     * {@code octave} entries further has half its period. That number is 128
     * times a power of two, up to 16,384. A scale has entries 0 to 16,383.
     */
    record Scale(int period, int octave) { }

    /**
     * The distance of each level of a pitch source from the note, in entries
     * of the scale: {@code entries.get(k)} is for level k. It has 1 to 16
     * entries. A positive one is a higher pitch than the note (SPEC.md 3.10).
     */
    record Detune(String name, List<Integer> entries) { }

    /** The registers of the YM2149 that a tune can write. The chip has two
     *  more, for its I/O ports, which are left to the host. */
    enum Register {
        R0, R1, R2, R3, R4, R5, R6, R7, R8, R9, R10, R11, R12, R13
    }

    /** The three voices of the YM2149. */
    enum Voice { A, B, C }

    /** The four timers of the MC68901. Each can run one effect. */
    enum Timer { A, B, C, D }

    /** The first divisor of a timer. A timer ticks at its clock divided by
     *  the prescaler and by the count. */
    enum Prescaler { BY_4, BY_10, BY_16, BY_50, BY_64, BY_100, BY_200 }
}
