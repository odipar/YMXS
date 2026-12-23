package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.SetTone;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/** Tunes with random registers, syncs and effects, for comparing the two
 *  trees. They have no errors, and many break the rules of SPEC.md 6. */
public final class Generated {

    private static final List<Source> SOURCES = List.of(
            Tunes.repeating("low", List.of(1, 2), 0), Tunes.once("short", List.of(3, 0)),
            Tunes.once("long", List.of(1, 2, 3, 2, 1, 2, 3, 0)));

    private static final List<Target> TARGETS = List.of(Tunes.setting(Register.R0),
            Tunes.setting(Register.R3), Tunes.setting(Register.R6), Tunes.setting(Register.R7),
            Tunes.setting(Register.R8), Tunes.setting(Register.R8), Tunes.setting(Register.R9),
            new SetTone(Voice.A, true));

    /** The values for R7 and for a volume, which often silence a voice. */
    private static final List<Integer> MIXERS = List.of(56, 57, 58, 7, 63, 0);
    private static final List<Integer> VOLUMES = List.of(0, 0, 9);

    private Generated() {}

    /** This many tunes of 2 to 30 rows. The same seed makes the same tunes. */
    public static Multi tunes(int count, long seed) {
        Random random = new Random(seed);
        List<Tune> tunes = new ArrayList<>();
        for (int at = 0; at < count; at++) {
            List<Row> rows = new ArrayList<>();
            for (int left = 2 + random.nextInt(29); left > 0; left--) {
                rows.add(row(random));
            }
            tunes.add(Lists.tune(50, random.nextInt(3) == 0 ? Tunes.once(rows)
                    : Tunes.repeating(rows, random.nextInt(rows.size()))));
        }
        return new Multi(tunes);
    }

    private static Row row(Random random) {
        Map<Register, Integer> registers = new EnumMap<>(Register.class);
        for (int at = 0; at <= 10; at++) {
            if (random.nextInt(4) == 0) {
                registers.put(Chip.register(at), at == 7 ? one(random, MIXERS)
                        : at > 7 ? one(random, VOLUMES) : random.nextInt(3));
            }
        }
        Map<Timer, Operation> operations = new EnumMap<>(Timer.class);
        if (random.nextInt(4) == 0) {
            operations.put(random.nextBoolean() ? Timer.A : Timer.B, operation(random));
        }
        Set<Voice> syncs = EnumSet.noneOf(Voice.class);
        if (random.nextInt(12) == 0) {
            syncs.add(one(random, List.of(Voice.values())));
        }
        return new Row(registers, operations, syncs, Map.of(), Set.of(), Set.of());
    }

    private static Operation operation(Random random) {
        int kind = random.nextInt(8);
        if (kind < 3) {
            return Tunes.STOP;
        }
        Prescaler prescaler = random.nextBoolean() ? Prescaler.BY_4 : Prescaler.BY_200;
        int count = 100 + random.nextInt(100);
        if (kind == 3) {
            return Tunes.retune(prescaler, count, false, random.nextBoolean());
        }
        Target target = one(random, TARGETS);
        if (kind == 4 || target instanceof SetTone) {
            return Lists.copying(target, prescaler, count, true, true, false, Map.of(),
                    new Cut(0, 0));
        }
        return Lists.start(target, one(random, SOURCES), Tunes.retune(prescaler, count, true,
                true), kind == 5, Map.of());
    }

    private static <T> T one(Random random, List<T> of) {
        return of.get(random.nextInt(of.size()));
    }
}
