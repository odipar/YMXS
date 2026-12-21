package org.ymxs;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * The tune data structure. These declarations are its specification, and
 * doc/SPEC.md defines what a player or an emulator does with them on an
 * Atari ST's YM2149 and MC68901.
 *
 * <p>The records here have no methods beyond their accessors. A structure
 * is read by a function outside it: {@link Chip} for the figures of the
 * two chips, {@link Tunes} for what is read off a structure, and
 * {@link Check} for the rules a structure must satisfy. Each reads by
 * pattern matching, so a shape added to a sealed interface stops them
 * compiling until they read it.
 *
 * <p>A form encodes a tune. doc/json.md defines one; a player's binary
 * layout is another. Each type here is independent of a form, and every
 * limit here follows from the two chips.
 */
public interface YMXS {

    /** Several tunes, which a host plays as a tune with subtunes. A multi
     *  of one tune is a single tune. */
    record Multi(List<Tune> tunes) { }

    /** One tune: its title, its sources and its transformations, which a
     *  start and a mapping select by number, and its rows, one a frame at
     *  the tune's rate (SPEC.md 1.3, 1.9). The author made the tune, the
     *  composer wrote its music, and the comments are lines of text about
     *  it, separated by line feeds; each is empty where a tune has none. */
    record Tune(String title, String composer, String writer, int rate,
                List<Source> sources, List<Transformation> transformations,
                Table<Row> table, String author, String comments) {

        /** A tune with an empty author and empty comments. */
        public Tune(String title, String composer, String writer, int rate,
                    List<Source> sources, List<Transformation> transformations,
                    Table<Row> table) {
            this(title, composer, writer, rate, sources, transformations, table, "", "");
        }
    }

    /** Rows, and the row they repeat to after the last row, or empty for
     *  a table that plays once. A tune's rows are one of these and so are
     *  a source's: the tune's advance one a frame, the source's one a
     *  tick, and that is the whole difference. */
    record Table<T>(List<T> rows, OptionalInt repeat) { }

    /** One row: the registers it sets, its operation on the effect of
     *  each timer, the voices whose square it syncs before it writes
     *  their periods (SPEC.md 3.9), the sync lengths it sets, 1 to 16
     *  steps (3.9.1), the timers it claims from the host before its frame
     *  and the timers it restores to the host after it (4.7). A register
     *  absent from the first map is one the row does not write; a timer
     *  absent from the second is one the row leaves running; a voice
     *  absent from the sync lengths keeps its length, 1 before a row sets
     *  it (1.6). */
    record Row(Map<Register, Integer> registers,
               Map<Timer, Operation> operations,
               Set<Voice> syncs, Map<Voice, Integer> syncSteps,
               Set<Timer> claims, Set<Timer> restores) { }

    /** One row's operation on the effect of one timer: a start, a change
     *  or a stop. An effect is a source connected to a target on one timer
     *  through a mapping, under a cut, at the rate its prescaler and count
     *  come to (SPEC.md 1.7). */
    sealed interface Operation permits Start, Change, Stop { }

    /**
     * Starts source {@code source} of the tune, or copy from frame where it
     * is 0, on the target the timer keeps after the row, with the fields
     * of {@code change}. A target the start has sets the target the timer
     * keeps; each field the change leaves has the value the timer keeps,
     * and a cut it leaves is the whole table of the source (SPEC.md 1.7).
     *
     * <p>With {@code deferred} set on a running effect, this start
     * remains pending until the last row of the cut of the running
     * effect. It keeps the values of its row while pending, even if a
     * {@link Change} changes the running effect (SPEC.md 3.5).
     */
    record Start(int source, Optional<Target> target, boolean deferred,
                 Change change) implements Operation { }

    /**
     * Sets each of the prescaler, the count, the parts of the mapping and
     * the cut it has: on the effect the timer runs, and as the values the
     * timer keeps for a later start. An absent field is one the change
     * leaves; {@code mapping} maps a register to the number of the
     * transformation of its part, 0 the identity, and a register absent
     * from it keeps its part. The two resets are those of a start
     * (SPEC.md 3.4). A change of the count bends a note; a change with
     * the place's reset set and no field restarts the source at the same
     * rate.
     */
    record Change(Optional<Prescaler> prescaler, OptionalInt count,
                  Map<Register, Integer> mapping, Optional<Cut> cut,
                  boolean timerReset, boolean placeReset)
            implements Operation { }

    /** The row stops the effect: its timer stops, and the effect is idle
     *  until a later row starts a source on it. */
    record Stop() implements Operation { }

    /**
     * The rows of its source that an effect reads, {@code first} to
     * {@code last}, each 0 to R - 1 of a source of R rows. After the last
     * row, the next tick of a source that repeats reads its repeat row where
     * the cut includes it, and the first row of the cut where it does not; a
     * source that plays once ends at the last row (SPEC.md 3.7).
     */
    record Cut(int first, int last) { }

    /**
     * Writes a row of one, two or three mapped source values to YM2149
     * registers in target order, value i through the part of register i
     * (SPEC.md 3.1.1).
     */
    sealed interface Target permits SetRegister, SetTone, SetNoise,
            SetEnvelope, SetVoice, SetBuzzer { }

    /**
     * Writes one mapped source value to a YM2149 register: {@code
     * setR0} to {@code setR13}.
     */
    record SetRegister(Register register) implements Target { }

    /** The tone period of one voice, fine then coarse; with {@code sync}
     *  set, as the writes of a sync of its square (SPEC.md 3.9). */
    record SetTone(Voice voice, boolean sync) implements Target { }

    /** The noise period and the volume of one voice. R6 is one register
     *  for the three voices, so two of these running at once write one
     *  period and the later tick's write remains. */
    record SetNoise(Voice voice) implements Target { }

    /** The envelope period, fine then coarse. */
    record SetEnvelope() implements Target { }

    /**
     * Writes tone fine, tone coarse and volume for one voice. Identity
     * parts preserve pitch while an optional transformation on the
     * volume scales volume levels. Volume bit 4 selects the envelope
     * generator. With {@code sync} set, the period is the writes of a
     * sync of its square, and the volume follows them (SPEC.md 3.9).
     */
    record SetVoice(Voice voice, boolean sync) implements Target { }

    /** The envelope period and the shape, which every write restarts. */
    record SetBuzzer() implements Target { }

    /**
     * A name and a table of rows read one a tick, each a list of one, two
     * or three values, every row of one length: the values a row the
     * target of an effect that runs it reads. Each value passes through
     * the part of its register before the target writes it: unchanged
     * through the identity, or as a lookup key through a transformation
     * (SPEC.md 3.2, 3.6).
     */
    record Source(String name, Table<List<Integer>> table) { }

    /**
     * A lookup table: source value k selects {@code entries.get(k)} as the
     * value written. The list has 1 to 256 entries, each 0 to 255; keys
     * run from 0 to the entry count minus one. A table scales sample
     * levels without copying the source, and the parts of a mapping select
     * it by number (SPEC.md 3.6).
     */
    record Transformation(String name, List<Integer> entries) { }

    /** One of the fourteen YM2149 registers a row sets and a target
     *  writes. Two of the chip's sixteen are its I/O ports, outside a
     *  tune. */
    enum Register {
        R0, R1, R2, R3, R4, R5, R6, R7, R8, R9, R10, R11, R12, R13
    }

    /** One of the three voices of the YM2149, which a target names where
     *  it writes the registers of one. */
    enum Voice { A, B, C }

    /** One of the MC68901's four timers. A row sets an effect on one, and
     *  the timer is the effect. */
    enum Timer { A, B, C, D }

    /** A timer's first divisor. Its rate is the clock divided by the
     *  prescaler times the count. */
    enum Prescaler { BY_4, BY_10, BY_16, BY_50, BY_64, BY_100, BY_200 }
}
