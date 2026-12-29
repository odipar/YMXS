package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Detune;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.PitchBuzzer;
import org.ymxs.YMXS.PitchTone;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Scale;
import org.ymxs.YMXS.SetTone;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/** Tunes with random registers, syncs and effects, for comparing the two
 *  trees. About half of them have scales, detunes, pitch targets, level parts
 *  and shape parts. They have no errors, and many break the rules of SPEC.md
 *  6. */
public final class Generated {

    private static final List<Source> SOURCES = List.of(
            Tunes.repeating("low", List.of(1, 2), 0), Tunes.once("short", List.of(3, 0)),
            Tunes.once("long", List.of(1, 2, 3, 2, 1, 2, 3, 0)));

    private static final List<Target> TARGETS = List.of(Tunes.setting(Register.R0),
            Tunes.setting(Register.R3), Tunes.setting(Register.R6), Tunes.setting(Register.R7),
            Tunes.setting(Register.R8), Tunes.setting(Register.R8), Tunes.setting(Register.R9),
            new SetTone(Voice.A, true));

    /** The pitch targets, and the sources for a tone and for the buzzer. The
     *  levels are 0 to 2. */
    private static final List<Target> PITCHES = List.of(new PitchTone(Voice.A),
            new PitchTone(Voice.B), new PitchTone(Voice.C), new PitchBuzzer());
    private static final List<Source> LEVELS = List.of(
            Tunes.repeating("triangle", List.of(0, 1, 2, 1), 0),
            Tunes.once("fall", List.of(2, 1, 0)));
    private static final List<Source> SHAPES = List.of(new Source("shapes",
            Tunes.repeating(List.of(List.of(0, 8), List.of(2, 10)), 1)),
            new Source("one shape", Tunes.once(List.of(List.of(1, 9)))));

    /** The transformations for a level part and for a shape part. They map the
     *  levels to 0 to 2, since each detune has these, and the shapes to 0 to
     *  15. */
    private static final List<Transformation> LEVEL_PARTS = List.of(
            new Transformation("down", List.of(2, 1, 0)),
            new Transformation("still", List.of(1, 1, 1, 1)));
    private static final List<Transformation> SHAPE_PARTS = List.of(new Transformation(
            "other shapes", List.of(0, 1, 2, 3, 4, 5, 6, 7, 14, 15, 0)));

    /** The names of the detunes in a tune with pitch targets. */
    private static final List<String> DETUNES = List.of("a", "b", "c");

    /** The values for R7 and for a volume, which often silence a voice. */
    private static final List<Integer> MIXERS = List.of(56, 57, 58, 7, 63, 0);
    private static final List<Integer> VOLUMES = List.of(0, 0, 9);

    private Generated() {}

    /** This many tunes of 2 to 30 rows. The same seed makes the same tunes. */
    public static Multi tunes(int count, long seed) {
        Random random = new Random(seed);
        List<Tune> tunes = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            boolean pitches = random.nextBoolean();
            List<Row> rows = new ArrayList<>();
            for (int left = 2 + random.nextInt(29); left > 0; left--) {
                rows.add(row(random, pitches));
            }
            Tune tune = Lists.tune(50, random.nextInt(3) == 0 ? Tunes.once(rows)
                    : Tunes.repeating(rows, random.nextInt(rows.size())));
            tunes.add(pitches ? scaled(random, tune) : tune);
        }
        return new Multi(tunes);
    }

    /** The tune with both scales, and with detunes of 3 to 16 entries. Each
     *  entry is -50 to 50. */
    private static Tune scaled(Random random, Tune tune) {
        List<Detune> detunes = new ArrayList<>();
        for (String name : DETUNES) {
            List<Integer> entries = new ArrayList<>();
            for (int left = 3 + random.nextInt(14); left > 0; left--) {
                entries.add(random.nextInt(101) - 50);
            }
            detunes.add(new Detune(name, entries));
        }
        return new Tune(tune.title(), tune.composer(), tune.writer(), tune.rate(),
                tune.sources(), tune.transformations(), tune.table(), tune.author(),
                tune.comments(), Optional.of(scale(random, 268_402_687)),
                Optional.of(scale(random, Integer.MAX_VALUE)), detunes);
    }

    /** A scale with a period of 1 to {@code most} for entry 0. */
    private static Scale scale(Random random, int most) {
        return new Scale(1 + random.nextInt(most), 128 << random.nextInt(8));
    }

    private static Row row(Random random, boolean pitches) {
        Map<Register, Integer> registers = new EnumMap<>(Register.class);
        for (int at = 0; at <= 10; at++) {
            if (random.nextInt(4) == 0) {
                registers.put(Chip.register(at), at == 7 ? one(random, MIXERS)
                        : at > 7 ? one(random, VOLUMES) : random.nextInt(3));
            }
        }
        Map<Timer, Operation> operations = new EnumMap<>(Timer.class);
        if (random.nextInt(4) == 0) {
            operations.put(random.nextBoolean() ? Timer.A : Timer.B,
                    operation(random, pitches));
        }
        Set<Voice> syncs = EnumSet.noneOf(Voice.class);
        if (random.nextInt(12) == 0) {
            syncs.add(one(random, List.of(Voice.values())));
        }
        return new Row(registers, operations, syncs, Map.of(), Set.of(), Set.of());
    }

    private static Operation operation(Random random, boolean pitches) {
        int kind = random.nextInt(8);
        if (kind < 3) {
            return Tunes.STOP;
        }
        Prescaler prescaler = random.nextBoolean() ? Prescaler.BY_4 : Prescaler.BY_200;
        int count = 100 + random.nextInt(100);
        if (kind == 3) {
            Change change = Tunes.retune(prescaler, count, false, random.nextBoolean());
            return pitches ? pitched(random, change, random.nextBoolean(), random.nextBoolean())
                    : change;
        }
        if (pitches && random.nextBoolean()) {
            Target target = one(random, PITCHES);
            return Lists.start(target, one(random, target instanceof PitchBuzzer ? SHAPES
                    : LEVELS), pitched(random, Tunes.retune(prescaler, count, true, true), true,
                    true), kind == 5, Map.of());
        }
        Target target = one(random, TARGETS);
        if (kind == 4 || target instanceof SetTone) {
            return Lists.copying(target, prescaler, count, true, true, false, Map.of(),
                    new Cut(0, 0));
        }
        return Lists.start(target, one(random, SOURCES), Tunes.retune(prescaler, count, true,
                true), kind == 5, Map.of());
    }

    /** The change with a note, a detune or both, and at random a level part and
     *  a shape part. A note is 100 to 16,099, so with each entry of a detune it
     *  is in the scale. */
    private static Change pitched(Random random, Change change, boolean note,
            boolean detune) {
        return new Change(change.prescaler(), change.count(), change.mapping(), change.cut(),
                note ? OptionalInt.of(100 + random.nextInt(16_000)) : OptionalInt.empty(),
                detune ? OptionalInt.of(1 + random.nextInt(DETUNES.size()))
                        : OptionalInt.empty(),
                part(random, LEVEL_PARTS), part(random, SHAPE_PARTS), change.timerReset(),
                change.placeReset());
    }

    /** A part that a change sets, or no part. */
    private static OptionalInt part(Random random, List<Transformation> of) {
        return switch (random.nextInt(4)) {
            case 0, 1 -> OptionalInt.empty();
            case 2 -> OptionalInt.of(Tunes.IDENTITY);
            default -> OptionalInt.of(Lists.transformation(one(random, of)));
        };
    }

    private static <T> T one(Random random, List<T> of) {
        return of.get(random.nextInt(of.size()));
    }
}
