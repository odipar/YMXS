package org.ymxs;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.SetVoice;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * The tunes of SPEC.md 3.6.5: a fade of voice A, which changes the part of
 * its volume in each frame, from {@code V15} to {@code V0}, and a start of
 * {@code setVoiceA} with a transformation for only the volume.
 */
final class Fade {

    private Fade() {}

    /** The number of entries of {@code Vn}, one for each volume, 0 to 15. */
    static final int VOLUMES = 16;

    /** {@code Vn} of SPEC.md 3.6.5: 16 entries, where entry k is k × n / 15. */
    static Transformation volumes(int n) {
        List<Integer> entries = new ArrayList<>();
        for (int key = 0; key < VOLUMES; key++) {
            entries.add(key * n / 15);
        }
        return new Transformation("V" + n, entries);
    }

    /** A note on voice A with a period of 284 and a volume of 15, in one row
     *  that repeats. */
    static final Source NOTE = new Source("note", Tunes.repeating(
            List.of(List.of(28, 1, 15)), 0));

    /** A chord of two rows on voice A, with volumes 15 and 12. */
    static final Source CHORD = new Source("chord", Tunes.repeating(
            List.of(List.of(28, 1, 15), List.of(214, 0, 12)), 0));

    /** A start of {@code source} on {@code setVoiceA} with {@code mapping},
     *  at 64 ticks a second and with both resets. */
    static Start voice(Source source, Map<Register, Integer> mapping) {
        return Lists.start(new SetVoice(Voice.A, false), source,
                Tunes.retune(Prescaler.BY_200, 192, true, true), false, mapping);
    }

    /** A mapping with {@code Vn} for the volume of voice A, R8. */
    static Map<Register, Integer> volume(int n) {
        return Lists.through(Register.R8, volumes(n));
    }

    /** The number of rows of the fade. */
    static final int ROWS = 23;

    /**
     * The fade. Row 0 starts the note with the identity for every register.
     * Rows 1 to 16 change the part of its volume, from {@code V15} to
     * {@code V0}. Rows 17 to 21 are empty, and row 22 stops the timer and
     * sets the volume to 0. It plays once, at 50 Hz.
     */
    static Tune tune() {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(Map.of(Register.R7, 62),
                Map.of(Timer.A, voice(NOTE, Map.of())), Set.of(), Map.of(), Set.of(), Set.of()));
        for (int n = 15; n >= 0; n--) {
            rows.add(new Row(Map.of(), Map.of(Timer.A, Tunes.remap(volume(n))), Set.of(), Map.of(), Set.of(), Set.of()));
        }
        while (rows.size() < ROWS - 1) {
            rows.add(Tunes.EMPTY);
        }
        rows.add(new Row(Map.of(Register.R8, 0), Map.of(Timer.A, Tunes.STOP), Set.of(), Map.of(), Set.of(), Set.of()));
        return Lists.tune("a fade", "", "Fade", 50, Tunes.once(rows));
    }

    /** The chord with {@code V5} for its volume. Row 0 of two starts it, and
     *  the tune repeats to that row. */
    static Tune wide() {
        return Lists.tune("a quieter chord", "", "Fade", 50, Tunes.repeating(List.of(
                new Row(Map.of(Register.R7, 62), Map.of(Timer.A, voice(CHORD, volume(5))), Set.of(), Map.of(), Set.of(), Set.of()),
                Tunes.EMPTY), 0));
    }
}
