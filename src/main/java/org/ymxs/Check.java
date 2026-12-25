package org.ymxs;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;
import org.ymxs.Unheard.Place;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Cut;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Prescaler;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Table;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;
import org.ymxs.Tunes.Kept;

/**
 * Checks a tune against the rules of SPEC.md, in two parts.
 *
 * <p>{@link #of} finds errors (SPEC.md 1.11): a value that does not fit a
 * register, a count that a timer cannot count, or a number of a source that
 * the tune does not have. A player cannot play such a tune.
 *
 * <p>{@link #writing} finds warnings (SPEC.md 6). These rules are about
 * several rows together, such as a row that writes a register while an effect
 * runs on it. A tune that breaks one plays, but may sound different from what
 * its writer meant.
 *
 * <p>Each function returns every fault, so that a writer can correct them in
 * one go. {@link #must} throws instead. Errors of a file, such as a missing
 * key, are reported by its reader.
 */
public final class Check {

    private Check() {
    }

    /** The errors of {@code multi}. The list is empty where it has none. */
    public static List<String> of(Multi multi) {
        List<String> said = new ArrayList<>();
        if (multi.tunes().isEmpty()) {
            said.add("a multi of no tunes: a host plays one");
        }
        for (int at = 0; at < multi.tunes().size(); at++) {
            for (String one : of(multi.tunes().get(at))) {
                said.add("tune " + (at + 1) + ": " + one);
            }
        }
        return said;
    }

    /** The errors of {@code tune}, in the order of SPEC.md 1.12: the rate,
     *  the table, the transformations, the rows, and then the rows of the
     *  loop with the values kept across the wrap. An error of a
     *  transformation starts with its number and name. */
    public static List<String> of(Tune tune) {
        return of(tune, new Work());
    }

    /** Counts the work of a check, for a test of its cost: the rows read to
     *  find starts, the starts read, and the source rows read for the mapping
     *  of a change. */
    static final class Work {
        int rows;
        int starts;
        int sources;
    }

    /** {@link #of(Tune)}, which also counts its work. To keep the cost low,
     *  the starts on a timer are read once, and so is each different mapping
     *  and each different cut. */
    static List<String> of(Tune tune, Work work) {
        List<String> said = new ArrayList<>();
        if (tune.rate() < 1) {
            said.add("a rate of " + tune.rate() + ": a player is called at least once a"
                    + " second");
        }
        if (tune.table().rows().size() > Tunes.MOST_ROWS) {
            said.add(tooManyRows(tune.table().rows().size()));
        }
        said.addAll(table(tune.table(), "the tune"));
        List<Transformation> transformations = tune.transformations();
        for (int at = 0; at < transformations.size(); at++) {
            for (String one : of(transformations.get(at))) {
                said.add("transformation " + (at + 1) + ", "
                        + named(transformations.get(at).name()) + ": " + one);
            }
        }
        // a change is checked against every start on its timer, earlier and
        // later; the values a timer keeps follow from the rows in order
        // (SPEC.md 1.11)
        List<Row> rows = tune.table().rows();
        List<Map<Timer, Kept>> kept = Tunes.kept(rows);
        List<Map<Timer, Waiting>> waiting = waiting(Map.of(), Map.of(), rows, kept);
        Changes starts = new Changes(tune, kept);
        // the host has each explicit timer before row 0, and then the claims
        // and restores of the rows move it (SPEC.md 1.11)
        Set<Timer> explicit = Tunes.explicit(tune);
        Set<Timer> claimed = EnumSet.noneOf(Timer.class);
        List<Set<Timer>> before = new ArrayList<>();
        for (int at = 0; at < rows.size(); at++) {
            before.add(EnumSet.copyOf(claimed));
            List<String> row = of(starts, rows.get(at), kept.get(at), waiting.get(at),
                    work);
            row.addAll(ownership(rows.get(at), explicit, claimed));
            for (String one : row) {
                said.add("row " + at + ": " + one);
            }
        }
        OptionalInt repeat = tune.table().repeat();
        if (repeat.isPresent() && repeat.getAsInt() >= 0 && repeat.getAsInt() < rows.size()) {
            if (said.isEmpty()) {
                said.addAll(loop(tune, repeat.getAsInt(), kept, waiting, work));
            }
            Set<Timer> again = before.get(repeat.getAsInt());
            for (Timer timer : explicit) {
                if (claimed.contains(timer) != again.contains(timer)) {
                    said.add(claimed.contains(timer)
                            ? "the tune has Timer " + timer + " after the last row, and the"
                                    + " host before the repeat row"
                            : "the host has Timer " + timer + " after the last row, and the"
                                    + " tune before the repeat row");
                }
            }
        }
        return said;
    }

    /**
     * The errors of the rows from the repeat row on that appear only in the
     * loop, for a tune without an error in its first pass (SPEC.md 1.11,
     * 1.12). An operation that leaves a field out has the value there that
     * its timer keeps across the wrap. Every later loop has the same values.
     *
     * <p>{@code first} is the values after each row in the first pass, and
     * {@code before} those of {@link Waiting} before each row. Where the loop
     * has the same values before and after the repeat row, it has them for
     * every later row, and has no other errors. Otherwise an operation is
     * checked again where its timer has other values than in the first pass.
     * A change of the mapping is always checked again, because a start on its
     * timer can have other values.
     */
    private static List<String> loop(Tune tune, int repeat, List<Map<Timer, Kept>> first,
                                     List<Map<Timer, Waiting>> before, Work work) {
        List<Row> rows = tune.table().rows();
        List<Row> again = rows.subList(repeat, rows.size());
        List<Map<Timer, Kept>> kept = new ArrayList<>(first.subList(0, repeat));
        kept.addAll(Tunes.kept(first.getLast(), again));
        List<Map<Timer, Waiting>> waiting = new ArrayList<>(before.subList(0, repeat));
        waiting.addAll(waiting(before.getLast(), first.getLast(), again,
                kept.subList(repeat, rows.size())));
        if (kept.get(repeat).equals(first.get(repeat)) && waiting.subList(repeat, repeat + 2)
                .equals(before.subList(repeat, repeat + 2))) {
            return List.of();
        }
        List<String> said = new ArrayList<>();
        Changes starts = new Changes(tune, kept);
        for (int at = repeat; at < rows.size(); at++) {
            for (Map.Entry<Timer, Operation> one : Tunes.operations(rows.get(at)).entrySet()) {
                Timer timer = one.getKey();
                Kept after = kept.get(at).getOrDefault(timer, Kept.NONE);
                boolean remaps = one.getValue() instanceof Change change
                        && !change.mapping().isEmpty();
                Waiting waits = waiting.get(at).getOrDefault(timer, Waiting.NONE);
                if (!remaps && after.equals(first.get(at).get(timer))
                        && waits.equals(before.get(at).getOrDefault(timer, Waiting.NONE))) {
                    continue;
                }
                for (String wrong : of(starts, timer, one.getValue(), after, waits, work)) {
                    said.add("row " + at + ", after the wrap: Timer " + timer + ": " + wrong);
                }
            }
        }
        return said;
    }

    /**
     * What the check follows for one timer after a deferred start: the
     * fastest prescaler and count that its effect can have beside the kept
     * ones (SPEC.md 1.11). A deferred start replaces the kept values at its
     * row, and the effect before it goes on with the earlier values up to the
     * switch. Then the effect has the values of the start. The row of the
     * switch is an estimate, so both count up to the next start that is not
     * deferred, stop or restore.
     *
     * @param runs whether the timer has a start since its last stop or
     *     restore
     * @param saved the values of the last deferred start
     */
    private record Waiting(boolean runs, Optional<Prescaler> prescaler, OptionalInt count,
            Kept saved) {

        static final Waiting NONE = new Waiting(false, Optional.empty(), OptionalInt.empty(),
                Kept.NONE);

        /** These values after {@code operation}. {@code before} and
         *  {@code after} are the kept values before and after it. */
        Waiting after(Operation operation, Kept before, Kept after) {
            return switch (operation) {
                case Start start when start.deferred() && runs -> new Waiting(true,
                        faster(prescaler, before.prescaler()),
                        faster(count, before.count()), after);
                case Start ignored -> new Waiting(true, Optional.empty(), OptionalInt.empty(),
                        Kept.NONE);
                case Change change -> new Waiting(runs,
                        change.prescaler().isEmpty() ? prescaler : saved.prescaler(),
                        change.count().isEmpty() ? count
                                : faster(OptionalInt.empty(), saved.count()), saved);
                case Stop ignored -> NONE;
            };
        }

        /** The prescaler with the lower divisor, or the one that is set. */
        static Optional<Prescaler> faster(Optional<Prescaler> one, Optional<Prescaler> other) {
            return one.isEmpty() || other.isPresent()
                    && Chip.divides(other.get()) < Chip.divides(one.get()) ? other : one;
        }

        /** The lower count, or the one that is set. A count outside a byte
         *  has an error on the row that sets it, and is left out here. */
        static OptionalInt faster(OptionalInt one, OptionalInt other) {
            return other.isEmpty() || !Check.count(other.getAsInt()).isEmpty()
                    || one.isPresent()
                    && Chip.ticks(one.getAsInt()) <= Chip.ticks(other.getAsInt()) ? one : other;
        }
    }

    /** The {@link Waiting} of the timers before each of these rows, and after
     *  the last one. {@code waiting} and {@code before} are those before the
     *  first row, and {@code kept} is the values after each row. A timer
     *  without an entry has {@link Waiting#NONE}, and so has each timer of a
     *  tune without a deferred start. */
    private static List<Map<Timer, Waiting>> waiting(Map<Timer, Waiting> waiting,
            Map<Timer, Kept> before, List<Row> rows, List<Map<Timer, Kept>> kept) {
        if (waiting.isEmpty() && rows.stream()
                .flatMap(row -> row.operations().values().stream())
                .noneMatch(one -> one instanceof Start start && start.deferred())) {
            return Collections.nCopies(rows.size() + 1, Map.of());
        }
        List<Map<Timer, Waiting>> out = new ArrayList<>();
        out.add(waiting);
        for (int at = 0; at < rows.size(); at++) {
            if (rows.get(at).operations().isEmpty() && rows.get(at).restores().isEmpty()) {
                out.add(out.getLast());
                continue;
            }
            Map<Timer, Kept> earlier = at == 0 ? before : kept.get(at - 1);
            Map<Timer, Kept> later = kept.get(at);
            Map<Timer, Waiting> now = new EnumMap<>(Timer.class);
            now.putAll(out.getLast());
            rows.get(at).operations().forEach((timer, one) -> now.put(timer,
                    now.getOrDefault(timer, Waiting.NONE).after(one,
                            earlier.getOrDefault(timer, Kept.NONE),
                            later.getOrDefault(timer, Kept.NONE))));
            now.keySet().removeAll(rows.get(at).restores());
            now.values().removeIf(Waiting.NONE::equals);
            out.add(now);
        }
        return out;
    }

    /** The errors of one row about explicit timers (SPEC.md 1.12, per row,
     *  step 4). {@code claimed} is the explicit timers that the tune has
     *  before the row, and is updated to those after it. A timer belongs to
     *  the tune in the frame of the row that claims it, and to the host after
     *  the frame that restores it (4.7). */
    private static List<String> ownership(Row row, Set<Timer> explicit, Set<Timer> claimed) {
        List<String> said = new ArrayList<>();
        for (Timer timer : explicit) {
            if (row.claims().contains(timer)) {
                if (claimed.contains(timer)) {
                    said.add("Timer " + timer + ": a claim of a timer the tune has already");
                }
                claimed.add(timer);
            }
            Operation operation = row.operations().get(timer);
            if (operation != null && !claimed.contains(timer)) {
                said.add("Timer " + timer + ": " + switch (operation) {
                    case Start start -> "a start on a timer the host has";
                    case Change change -> "a change on a timer the host has";
                    case Stop stop -> "a stop on a timer the host has";
                });
            }
            if (row.restores().contains(timer)) {
                if (!claimed.contains(timer)) {
                    said.add("Timer " + timer + ": a restore of a timer the host has"
                            + " already");
                }
                claimed.remove(timer);
            }
        }
        return said;
    }

    /** The errors of one row: its registers, the operation on each timer, and
     *  the sync lengths. {@code starts} is the starts of the tune on each
     *  timer, {@code kept} the values that each timer keeps after the row,
     *  and {@code waiting} those beside them. A voice keeps its sync length,
     *  so a wrong length is reported once, for the row that sets it. */
    private static List<String> of(Changes starts, Row row, Map<Timer, Kept> kept,
                                   Map<Timer, Waiting> waiting, Work work) {
        List<String> said = new ArrayList<>();
        for (Map.Entry<Register, Integer> one : Tunes.registers(row).entrySet()) {
            int most = Chip.most(one.getKey());
            if (one.getValue() < 0 || one.getValue() > most) {
                said.add(one.getKey() + " is 0 to " + most + ", and this row sets it to "
                        + one.getValue());
            }
        }
        for (Map.Entry<Timer, Operation> one : Tunes.operations(row).entrySet()) {
            for (String wrong : of(starts, one.getKey(), one.getValue(),
                    kept.getOrDefault(one.getKey(), Kept.NONE),
                    waiting.getOrDefault(one.getKey(), Waiting.NONE), work)) {
                said.add("Timer " + one.getKey() + ": " + wrong);
            }
        }
        for (Voice voice : Voice.values()) {
            Integer steps = row.syncSteps().get(voice);
            if (steps != null && (steps < 1 || steps > Tunes.MOST_STEPS)) {
                said.add("a sync length of " + steps + " for voice " + voice + ": a sync is 1"
                        + " to " + Tunes.MOST_STEPS + " steps");
            }
        }
        return said;
    }

    /** The errors of the operation on one timer, in the order of SPEC.md
     *  1.12, per timer. {@code kept} is the values that the timer keeps
     *  after the row. A start is checked with these, since it may have left
     *  some of them out. The rate of a change is checked with {@code waits}
     *  too, and its mapping and its cut against every start on the timer, in
     *  {@code starts}. */
    private static List<String> of(Changes starts, Timer timer, Operation effect,
                                   Kept kept, Waiting waits, Work work) {
        Tune tune = starts.tune;
        return switch (effect) {
            case Start start -> {
                List<String> said = new ArrayList<>();
                boolean selects = Tunes.selects(tune, start.source());
                if (!selects) {
                    said.add("a start of source " + start.source() + ", and the tune has "
                            + tune.sources().size());
                }
                if (kept.target().isEmpty()) {
                    said.add("a start of no target, and this timer keeps none");
                }
                if (kept.prescaler().isEmpty()) {
                    said.add("a start of no prescaler, and this timer keeps none");
                }
                if (kept.count().isEmpty()) {
                    said.add("a start of no count, and this timer keeps none");
                }
                said.addAll(rated(start.change(), kept, Waiting.NONE));
                if (selects && kept.target().isPresent()) {
                    said.addAll(runs(tune, start, kept.target().get(), kept));
                }
                said.addAll(numbered(start.change(), tune));
                yield said;
            }
            case Change change -> {
                List<String> said = new ArrayList<>();
                if (change.prescaler().isEmpty() && change.count().isEmpty()
                        && change.mapping().isEmpty() && change.cut().isEmpty()
                        && !change.timerReset() && !change.placeReset()) {
                    said.add("a change of no field and no reset: a change sets one at least");
                }
                // the rate was reported already for the row that set it,
                // where this change has only a mapping or a cut
                if (change.prescaler().isPresent() || change.count().isPresent()) {
                    said.addAll(rated(change, kept, waits));
                }
                said.addAll(numbered(change, tune));
                if (!change.mapping().isEmpty()) {
                    said.addAll(starts.on(timer, work).ofMapping(change.mapping(), work));
                }
                if (change.cut().isPresent()) {
                    said.addAll(starts.on(timer, work).ofCut(change.cut().get()));
                }
                yield said;
            }
            case Stop ignored -> List.of();
        };
    }

    /** The errors of the rate of a change: its count, and then the ticks a
     *  second of the prescaler and count that the timer keeps after it
     *  (SPEC.md 1.11). For a field that the change leaves out the value in
     *  {@code waits} counts too, and the highest rate is reported. */
    private static List<String> rated(Change change, Kept kept, Waiting waits) {
        List<String> said = new ArrayList<>();
        change.count().ifPresent(count -> said.addAll(count(count)));
        Optional<Prescaler> prescaler = change.prescaler().isPresent() ? kept.prescaler()
                : Waiting.faster(kept.prescaler(), waits.prescaler());
        OptionalInt count = change.count().isPresent() ? kept.count()
                : Waiting.faster(kept.count(), waits.count());
        if (prescaler.isPresent() && count.isPresent()) {
            said.addAll(rate(prescaler.get(), count.getAsInt()));
        }
        return said;
    }

    /** An error for each number in the mapping of a change that no
     *  transformation of the tune has, in register order (SPEC.md 1.11,
     *  1.12). */
    private static List<String> numbered(Change change, Tune tune) {
        List<String> said = new ArrayList<>();
        int most = tune.transformations().size();
        for (int part : Tunes.ordered(change.mapping()).values()) {
            if (part < 0 || part > most) {
                said.add("a mapping through transformation " + part + ", and the tune has "
                        + most);
            }
        }
        return said;
    }

    /** The errors of the cut of a start, for a source of {@code rows} rows. A
     *  source without rows has another error, so its cut is not checked
     *  (SPEC.md 1.12). Copy from frame has one row (SPEC.md 3.8.4). */
    private static List<String> cut(Cut cut, int rows) {
        if (rows == 0) {
            return List.of();
        }
        List<String> said = new ArrayList<>(within(cut, rows));
        said.addAll(ordered(cut));
        return said;
    }

    /** An error for the first and for the last row of a cut, where it is
     *  outside the {@code rows} rows of the source (SPEC.md 3.7.1). */
    private static List<String> within(Cut cut, int rows) {
        List<String> said = new ArrayList<>();
        if (cut.first() < 0 || cut.first() >= rows) {
            said.add("the source has " + rows + " rows and the cut begins at row "
                    + cut.first());
        }
        if (cut.last() < 0 || cut.last() >= rows) {
            said.add("the source has " + rows + " rows and the cut ends at row "
                    + cut.last());
        }
        return said;
    }

    /** The error of a cut that ends before it begins (SPEC.md 3.7.1). */
    private static List<String> ordered(Cut cut) {
        if (cut.last() < cut.first()) {
            return List.of("a cut of rows " + cut.first() + " to " + cut.last()
                    + ": a cut ends at or after the row it begins at");
        }
        return List.of();
    }

    /** The error of a change whose cut begins below row 0. It does not depend
     *  on a source, so it is also found on a timer without a start (SPEC.md
     *  1.12). */
    private static List<String> begins(Cut cut) {
        if (cut.first() < 0) {
            return List.of("a cut of rows " + cut.first() + " to " + cut.last()
                    + ": a cut begins at row 0 or after it");
        }
        return List.of();
    }

    /** The errors of a transformation: its number of entries, and then each
     *  entry that is outside a byte. */
    public static List<String> of(Transformation transformation) {
        List<String> said = new ArrayList<>();
        List<Integer> entries = transformation.entries();
        if (!sized(transformation)) {
            said.add("the transformation has " + entries.size() + " entries, and a"
                    + " transformation has 1 to " + MOST_ENTRIES);
        }
        for (int key = 0; key < entries.size(); key++) {
            if (entries.get(key) < 0 || entries.get(key) > MOST_ENTRY) {
                said.add("entry " + key + " is " + entries.get(key) + ", and an entry is 0 to "
                        + MOST_ENTRY);
            }
        }
        return said;
    }

    /** The most entries of a transformation. A source value is a byte
     *  (SPEC.md 3.6.1, 3.6.5). */
    private static final int MOST_ENTRIES = 256;

    /** The largest entry of a transformation (SPEC.md 3.6.1). */
    private static final int MOST_ENTRY = 255;

    /** The most values in a row of a source (SPEC.md 1.8). */
    private static final int MOST_VALUES = 3;

    /** Whether the number of entries is allowed (SPEC.md 3.6.1). */
    private static boolean sized(Transformation transformation) {
        int entries = transformation.entries().size();
        return entries >= 1 && entries <= MOST_ENTRIES;
    }

    /** The largest source value that a transformation can map (SPEC.md
     *  3.6.1). */
    private static int lastKey(Transformation transformation) {
        return transformation.entries().size() - 1;
    }

    /** The transformation with number {@code part}. It is null for the
     *  identity, and also for a number that the tune does not have, which is
     *  reported as an error of the mapping. */
    private static @Nullable Transformation through(Tune tune, int part) {
        return part >= 1 && part <= tune.transformations().size()
                ? tune.transformations().get(part - 1) : null;
    }

    /** The error of a source value that is too large for its transformation:
     *  value {@code i} of row {@code at}. With {@code copy} the value is that
     *  of a register in row {@code at} of the tune (SPEC.md 3.8.4). */
    private static String key(Target target, boolean copy, int at, int i, int value,
                              Transformation transformation) {
        if (copy) {
            return "row " + at + " sets " + Tunes.registers(target).get(i) + " to " + value
                    + ", which copy from frame on " + Tunes.name(target) + " reads, and a"
                    + " key is 0 to " + lastKey(transformation);
        }
        return "a source on " + Tunes.name(target) + " whose row " + at + " is " + value
                + ", and a key is 0 to " + lastKey(transformation);
    }

    /** A row of values to check, with its number. A value is null where a row
     *  of the tune does not set that register. */
    private record Read(int at, List<@Nullable Integer> values) {
    }

    /** The rows to check for a start of source {@code number} on
     *  {@code target}. For copy from frame these are the rows of the tune
     *  that set a register of the target. A value that does not fit its
     *  register is null there, since it is an error of that row already
     *  (SPEC.md 3.8.4). */
    private static List<Read> reads(Tune tune, int number, Target target) {
        List<Read> out = new ArrayList<>();
        Source source = Tunes.source(tune, number);
        if (source != null) {
            List<List<Integer>> rows = source.table().rows();
            for (int at = 0; at < rows.size(); at++) {
                out.add(new Read(at, new ArrayList<>(rows.get(at))));
            }
            return out;
        }
        List<Register> registers = Tunes.registers(target);
        List<Row> rows = tune.table().rows();
        for (int at = 0; at < rows.size(); at++) {
            List<@Nullable Integer> values = new ArrayList<>();
            boolean any = false;
            for (Register register : registers) {
                Integer value = rows.get(at).registers().get(register);
                boolean fits = value != null && value >= 0 && value <= Chip.most(register);
                values.add(fits ? value : null);
                any = any || fits;
            }
            if (any) {
                out.add(new Read(at, values));
            }
        }
        return out;
    }

    /**
     * The errors of a source that do not depend on a target: its table, the
     * number of values in its rows, and values below 0. The upper limit of a
     * value depends on the register and the transformation, and is checked
     * for each start.
     */
    public static List<String> of(Source source) {
        List<String> said = new ArrayList<>(table(source.table(), "the source"));
        said.addAll(widths(source));
        said.addAll(below(source));
        return said;
    }

    /** The errors in the number of values: the first row without 1 to 3
     *  values, and the first row with another number than row 0 (SPEC.md
     *  1.11). */
    private static List<String> widths(Source source) {
        List<String> said = new ArrayList<>();
        List<List<Integer>> rows = source.table().rows();
        for (int at = 0; at < rows.size(); at++) {
            int width = rows.get(at).size();
            if (width < 1 || width > MOST_VALUES) {
                said.add("row " + at + " has " + width + " values, and a row of a source has"
                        + " 1 to " + MOST_VALUES);
                break;
            }
        }
        for (List<Integer> row : rows) {
            if (row.size() != rows.get(0).size()) {
                said.add("the source has rows of " + rows.get(0).size() + " and of "
                        + row.size() + " values, and a source has one width");
                break;
            }
        }
        return said;
    }

    /** An error for each value below 0, in row order. */
    private static List<String> below(Source source) {
        List<String> said = new ArrayList<>();
        List<List<Integer>> rows = source.table().rows();
        for (int at = 0; at < rows.size(); at++) {
            for (int value : rows.get(at)) {
                if (value < 0) {
                    said.add("row " + at + " is " + value + ", and a register is 0 upward");
                }
            }
        }
        return said;
    }

    /** The errors in the number of values, for a source that a start plays on
     *  {@code target}. Row 0 must have a value for each register of the
     *  target (SPEC.md 1.11). */
    private static List<String> widths(Source source, Target target) {
        List<String> said = widths(source);
        List<List<Integer>> rows = source.table().rows();
        if (!rows.isEmpty() && rows.get(0).size() != Tunes.columns(target)) {
            said.add("a source of " + rows.get(0).size() + " values a row on "
                    + Tunes.name(target) + ", which reads " + Tunes.columns(target));
        }
        return said;
    }

    /**
     * The errors of the source of a start, in the order of SPEC.md 1.12,
     * source checks.
     *
     * <ul>
     * <li>Its table, the number of values in its rows, and values below 0.
     * <li>Values too large for their register, or for their transformation.
     *     This is skipped where the rows do not have the number of values
     *     that the target writes.
     * <li>Results of a transformation that are too large for the register.
     * <li>The cut.
     * </ul>
     *
     * <p>{@code target} and {@code kept} are the target and the mapping that
     * the timer keeps after the row.
     */
    private static List<String> runs(Tune tune, Start start, Target target, Kept kept) {
        Source source = Tunes.source(tune, start.source());
        boolean copy = source == null;
        List<String> said = new ArrayList<>();
        boolean fits = true;
        if (source != null) {
            said.addAll(table(source.table(), "the source"));
            List<String> widths = widths(source, target);
            said.addAll(widths);
            fits = widths.isEmpty();
            said.addAll(below(source));
        }
        if (fits) {
            List<Integer> mosts = Tunes.mosts(target);
            List<Integer> parts = kept.parts(target);
            List<Read> rows = reads(tune, start.source(), target);
            for (Read row : rows) {
                for (int value = 0; value < row.values().size(); value++) {
                    Integer read = row.values().get(value);
                    if (read == null) {
                        continue;
                    }
                    int part = parts.get(value);
                    Transformation transformation = through(tune, part);
                    if (transformation != null) {
                        if (sized(transformation) && read > lastKey(transformation)) {
                            said.add(key(target, copy, row.at(), value, read, transformation));
                        }
                    } else if (part == Tunes.IDENTITY && read > mosts.get(value)) {
                        said.add("a source on " + Tunes.name(target) + " whose row " + row.at()
                                + " is " + read + ", and the target is 0 to "
                                + mosts.get(value));
                    }
                }
            }
            said.addAll(mapped(tune, target, copy, rows, parts, false));
        }
        said.addAll(cut(Tunes.cut(tune, start), Tunes.size(tune, start.source())));
        return said;
    }

    /**
     * The errors of mapped values that are too large for their register, in
     * the order of the source rows. {@code parts} has the number of a
     * transformation for each register. A value is skipped where its
     * transformation has an error or does not exist, since that was reported
     * before (SPEC.md 1.12).
     *
     * <p>For a change this also reports values that are too large through the
     * identity, or for their transformation. For a start both were checked
     * before.
     */
    private static List<String> mapped(Tune tune, Target target, boolean copy,
                                       List<Read> rows, List<Integer> parts, boolean change) {
        List<String> said = new ArrayList<>();
        List<Integer> mosts = Tunes.mosts(target);
        for (Read row : rows) {
            for (int value = 0; value < row.values().size(); value++) {
                Integer read = row.values().get(value);
                if (read == null) {
                    continue;
                }
                int part = parts.get(value);
                Transformation transformation = through(tune, part);
                int written;
                if (transformation != null) {
                    if (!sized(transformation) || read < 0) {
                        continue;
                    }
                    if (read > lastKey(transformation)) {
                        if (change) {
                            said.add(key(target, copy, row.at(), value, read, transformation));
                        }
                        continue;
                    }
                    written = Tunes.written(transformation, read);
                    if (written < 0 || written > MOST_ENTRY) {
                        continue;
                    }
                } else if (change && part == Tunes.IDENTITY) {
                    written = read;
                } else {
                    continue;
                }
                if (written <= mosts.get(value)) {
                    continue;
                }
                if (copy) {
                    said.add("row " + row.at() + " sets " + Tunes.registers(target).get(value)
                            + " to " + read + ", which maps to " + written + " on "
                            + Tunes.name(target) + ", and the target is 0 to "
                            + mosts.get(value));
                } else {
                    said.add("value " + value + " of row " + row.at() + " maps to " + written
                            + " on " + Tunes.name(target) + ", and the target is 0 to "
                            + mosts.get(value));
                }
            }
        }
        return said;
    }

    /** The starts on each timer, for the check of a change. They are read
     *  only for a timer that has a change with a mapping or a cut, at the
     *  first one. */
    private static final class Changes {

        final Tune tune;
        private final List<Map<Timer, Kept>> kept;
        private final Map<Timer, Starts> timers = new EnumMap<>(Timer.class);

        /** {@code kept} is the values that each timer keeps after each row. */
        Changes(Tune tune, List<Map<Timer, Kept>> kept) {
            this.tune = tune;
            this.kept = kept;
        }

        /** The starts on {@code timer}. The first call reads all rows. */
        Starts on(Timer timer, Work work) {
            Starts on = timers.get(timer);
            if (on == null) {
                on = new Starts(tune);
                List<Row> rows = tune.table().rows();
                for (int at = 0; at < rows.size(); at++) {
                    work.rows++;
                    if (rows.get(at).operations().get(timer) instanceof Start start) {
                        work.starts++;
                        on.add(at, start, kept.get(at).getOrDefault(timer, Kept.NONE));
                    }
                }
                timers.put(timer, on);
            }
            return on;
        }
    }

    /** A start, for the check of a change: its row and source, and the target
     *  and mapping that its timer keeps after the row. {@code fits} is
     *  whether the source has a value for each register of the target. */
    private record Begun(int row, int source, Target target, Kept kept, boolean fits) {
    }

    /**
     * The starts on one timer, in row order. A start with an error in its
     * source number or target is left out. {@code mappings} and {@code cuts}
     * have the errors of each mapping and cut that was checked before, so
     * that an equal one is not checked again.
     */
    private static final class Starts {

        private final Tune tune;
        private final List<Begun> begun = new ArrayList<>();
        private final Map<Map<Register, Integer>, List<String>> mappings = new HashMap<>();
        private final Map<Cut, List<String>> cuts = new HashMap<>();

        Starts(Tune tune) {
            this.tune = tune;
        }

        /** Adds the start at {@code row}. It is left out where the tune does
         *  not have its source, or the timer has no target: the start itself
         *  has the error (SPEC.md 1.12). */
        void add(int row, Start start, Kept kept) {
            if (!Tunes.selects(tune, start.source()) || kept.target().isEmpty()) {
                return;
            }
            Target target = kept.target().get();
            Source source = Tunes.source(tune, start.source());
            begun.add(new Begun(row, start.source(), target, kept,
                    source == null || widths(source, target).isEmpty()));
        }

        /**
         * The errors of a change to {@code cut}: a first row below 0, an end
         * before the beginning, and then, for each source that a start on
         * this timer plays, a row outside it. The last kind begins with
         * {@code start of row S: } (SPEC.md 1.12). A source without rows is
         * skipped.
         */
        List<String> ofCut(Cut cut) {
            List<String> said = cuts.get(cut);
            if (said == null) {
                said = new ArrayList<>(begins(cut));
                said.addAll(ordered(cut));
                Set<Integer> read = new HashSet<>();
                for (Begun one : begun) {
                    if (!read.add(one.source())) {
                        continue;
                    }
                    // copy from frame is a source of one row (SPEC.md 3.8.4)
                    int rows = Tunes.size(tune, one.source());
                    if (rows == 0) {
                        continue;
                    }
                    for (String line : within(cut, rows)) {
                        said.add("start of row " + one.row() + ": " + line);
                    }
                }
                said = List.copyOf(said);
                cuts.put(cut, said);
            }
            return said;
        }

        /** The errors of a change to {@code mapping} on this timer. */
        List<String> ofMapping(Map<Register, Integer> mapping, Work work) {
            List<String> said = mappings.get(mapping);
            if (said == null) {
                said = read(mapping, work);
                mappings.put(Map.copyOf(mapping), said);
            }
            return said;
        }

        /**
         * Checks a mapping against every start on the timer, before and after
         * the change. The registers that the mapping leaves out keep the part
         * they have at that start. An error begins with
         * {@code start of row S: } (SPEC.md 1.12).
         *
         * <p>Starts with the same source, target and parts are checked once,
         * for the first of them. A start is skipped where its source does not
         * have the number of values that its target writes.
         */
        private List<String> read(Map<Register, Integer> mapping, Work work) {
            List<String> said = new ArrayList<>();
            Set<List<Object>> read = new HashSet<>();
            for (Begun one : begun) {
                if (!one.fits()) {
                    continue;
                }
                List<Integer> parts = new ArrayList<>();
                for (Register register : Tunes.registers(one.target())) {
                    Integer part = mapping.get(register);
                    parts.add(part != null ? part : one.kept().part(register));
                }
                if (!read.add(List.of(one.source(), one.target(), parts))) {
                    continue;
                }
                List<Read> rows = reads(tune, one.source(), one.target());
                work.sources += rows.size();
                for (String line : mapped(tune, one.target(), one.source() == Tunes.FRAME,
                        rows, parts, true)) {
                    said.add("start of row " + one.row() + ": " + line);
                }
            }
            return List.copyOf(said);
        }
    }

    /** A name as it is written in a message (SPEC.md 1.12, json.md 8.1,
     *  csv.md 5.1, 5.4). A line feed in it becomes the two characters
     *  {@code \n} and a carriage return {@code \r}, so that the message stays
     *  on one line. */
    public static String named(String name) {
        return name.replace("\n", "\\n").replace("\r", "\\r");
    }

    /** The errors of a rate. A 68000 must be able to serve its ticks. Where
     *  the count itself is wrong only that is reported. */
    private static List<String> rate(Prescaler prescaler, int count) {
        if (count < 0 || count > Chip.MOST_COUNT) {
            return List.of();
        }
        int ticks = Chip.rate(prescaler, count);
        if (ticks > Chip.MOST_TICKS) {
            return List.of("a rate of " + ticks + " ticks a second: a 68000 at "
                    + Chip.CPU_CLOCK / 1000000 + " MHz enters an interrupt and leaves it"
                    + " in " + Chip.TICK_CYCLES + " cycles, so " + Chip.MOST_TICKS
                    + " a second is every cycle it has");
        }
        return List.of();
    }

    private static List<String> count(int count) {
        if (count < 0 || count > Chip.MOST_COUNT) {
            return List.of("a count of " + count + ": a timer's data register"
                    + " is a byte, 0 to " + Chip.MOST_COUNT + ", and 0 counts "
                    + Chip.ZERO_COUNTS);
        }
        return List.of();
    }

    /** The message for a tune with too many rows (SPEC.md 1.11). A reader
     *  checks this before it builds the rows (json.md 8.1, csv.md 5.1). */
    static String tooManyRows(int rows) {
        return "the tune has " + rows + " rows, and a tune has 1 to " + Tunes.MOST_ROWS;
    }

    private static List<String> table(Table<?> table, String what) {
        List<String> said = new ArrayList<>();
        if (table.rows().isEmpty()) {
            said.add(what + " has no rows: a clock reads one");
        }
        if (table.repeat().isPresent() && (table.repeat().getAsInt() < 0
                || table.repeat().getAsInt() >= table.rows().size())) {
            said.add(what + " has " + table.rows().size() + " rows and repeats to row "
                    + table.repeat().getAsInt());
        }
        return said;
    }

    /**
     * The warnings of SPEC.md 6. A tune that breaks one of these rules plays,
     * but may sound different from what its writer meant.
     *
     * <p>A tune has no row for the end of a source that plays once, so that
     * end is estimated from its rate ({@link Chip#frames}). A warning that
     * depends on it has that in its text.
     */
    public static List<String> writing(Tune tune) {
        return new Writing(tune, -1, null).run();
    }

    /**
     * What each row does with each period of rule 5, for {@link Unheard}.
     *
     * <p>The check goes through the loop twice, since an effect that no row
     * stops goes on from the last row to the repeat row. A row leaves a period
     * out only where it can do so in both passes.
     */
    static List<Place[]> places(Tune tune) {
        List<Row> rows = tune.table().rows();
        List<Row> twice = new ArrayList<>(rows);
        int repeat = tune.table().repeat().orElse(rows.size());
        twice.addAll(rows.subList(repeat, rows.size()));
        List<Place[]> places = new ArrayList<>();
        new Writing(Tunes.with(tune, twice), rows.size(), places).run();
        for (int at = rows.size(); at < places.size(); at++) {
            Place[] first = places.get(repeat + at - rows.size());
            Place[] second = places.get(at);
            for (int period = 0; period < first.length; period++) {
                if (first[period] == Place.COPIES || second[period] == Place.COPIES) {
                    first[period] = Place.COPIES;
                } else if (first[period] == Place.USES || second[period] == Place.USES) {
                    first[period] = Place.USES;
                } else if (first[period] != second[period]) {
                    first[period] = Place.KEEPS;
                }
            }
        }
        return places.subList(0, rows.size());
    }

    /** An effect that a start puts on a timer. The target, mapping, rate and
     *  cut are those at the row of the start, also for a deferred start that
     *  begins later (SPEC.md 1.7). */
    private record Effect(Start start, Kept kept, Target target, Cut cut) {

        /** Whether the source of the effect is copy from frame. */
        boolean copies() {
            return start.source() == Tunes.FRAME;
        }

        /** Whether both effects write the same registers, and both or neither
         *  of them by copy from frame. */
        boolean writesAs(Effect other) {
            return target.equals(other.target) && copies() == other.copies();
        }
    }

    /** What runs on one timer: the effect, its first row, the row on which it
     *  ends, and the rows that wrote one of its registers in that time. */
    private static final class Running {

        private final Effect effect;
        private final int from;
        private int until;
        private final boolean begun;
        // whether only a stop or another start ends this run for Unheard
        private boolean changed;
        // whether the tune has a warning of rule 1(d) for this effect
        private boolean wrapped;
        private int first = -1;
        private int last = -1;
        private int collisions;

        /** {@code begun} is set for a deferred start, whose first row is an
         *  estimate. */
        Running(Effect effect, int from, int until, boolean begun) {
            this.effect = effect;
            this.from = from;
            this.until = until;
            this.begun = begun;
        }

        Target target() {
            return effect.target();
        }

        /** Whether the first or the last row of this run is an estimate
         *  (6.3). */
        boolean reckoned() {
            return until != Integer.MAX_VALUE || begun;
        }

        void collides(int at) {
            if (first < 0) {
                first = at;
            }
            last = at;
            collisions++;
        }
    }

    /** The registers that can silence an input of the mixer: R7 and the
     *  volumes. */
    private static final List<Register> SILENCING = List.of(Register.R7, Register.R8,
            Register.R9, Register.R10);

    /** The inputs of the mixer that the value of a register silences, as the
     *  bits of SPEC.md 2.4. {@code reckoned} is set where the value depends
     *  on an estimate. */
    private record Silence(int inputs, boolean reckoned) { }

    /** The periods of rule 5: those of the tones of voices A to C, and that
     *  of the noise. */
    static final List<List<Register>> PERIODS = List.of(
            List.of(Register.R0, Register.R1), List.of(Register.R2, Register.R3),
            List.of(Register.R4, Register.R5), List.of(Register.R6));

    /** The inputs of the mixer that have one of these periods. */
    private static final int[] INPUTS = {0b000001, 0b000010, 0b000100, 0b111000};

    /** The place of the noise in both lists. */
    private static final int NOISE = 3;

    /** The warnings of rule 5 for one period: one for its rows, and one for
     *  each timer. */
    private static final int SETTERS = 1 + Timer.values().length;

    /** The rows that break rule 5 for one period: the rows that set it, or
     *  those in which one timer runs on it. */
    private static final class Breaches {

        private final int first;
        private final Register register;
        private int last;
        private int rows;
        private boolean reckoned;

        /** {@code register} is for the text of the warning. */
        Breaches(int first, Register register) {
            this.first = first;
            this.register = register;
        }
    }

    /** The end of a warning that depends on an estimate. */
    private static final String RECKONED = ", which rests on how long a source that plays"
            + " once runs, reckoned from its rate";

    /** Goes through the rows, and follows what runs on each timer and the
     *  values that it keeps. */
    private static final class Writing {

        private final Tune tune;
        private final List<String> said = new ArrayList<>();
        private final Map<Timer, Running> running = new EnumMap<>(Timer.class);
        private final Map<Timer, Effect> pending = new EnumMap<>(Timer.class);
        /** For {@link Unheard}: the pending starts that a later one replaced.
         *  Each can have begun before that row, since the end before it is an
         *  estimate. One is enough for each target, and one with copy from
         *  frame. */
        private final Map<Timer, List<Effect>> dropped = new EnumMap<>(Timer.class);
        private final Map<Timer, Kept> kept = new EnumMap<>(Timer.class);
        // the registers set so far, for rule 4
        private final Set<Register> set = EnumSet.noneOf(Register.class);
        // the values of R7 to R10 for rule 5; one without an entry is
        // unknown, and counts as heard
        private final Map<Register, Silence> silences = new EnumMap<>(Register.class);
        // for each timer the registers of the effects that a deferred start
        // has replaced, up to the next start that is not deferred, stop or
        // restore: the switch is an estimate, so such an effect can still run
        private final Map<Timer, Set<Register>> replaced = new EnumMap<>(Timer.class);
        // the breaches of rule 5, by SETTERS * period, plus 0 for the rows that
        // set it or 1 to 4 for the timer that runs on it
        private final Map<Integer, Breaches> breaches = new TreeMap<>();
        // the row at which the rows of the loop come again, or -1, and what
        // each row does with each period: both for Unheard
        private final int again;
        private final @Nullable List<Place[]> places;
        // for each row its breaches of rules 1(a), 1(f) and 2 in the first
        // pass: a bit for each timer, for each voice on each timer, and for
        // each other timer on each timer
        private final int[] broken;
        // how far a row number is ahead of the row of the tune: 0 in the first
        // pass
        private int ahead;

        Writing(Tune tune, int again, @Nullable List<Place[]> places) {
            this.tune = tune;
            this.again = again;
            this.places = places;
            this.broken = new int[tune.table().rows().size()];
        }

        List<String> run() {
            List<Row> rows = tune.table().rows();
            for (int at = 0; at < rows.size(); at++) {
                begin(at, rows.get(at));
                Map<Timer, Operation> here = Tunes.operations(rows.get(at));
                for (Map.Entry<Timer, Operation> one : here.entrySet()) {
                    kept.put(one.getKey(), kept.getOrDefault(one.getKey(), Kept.NONE)
                            .after(one.getValue()));
                    effect(at, one.getKey(), one.getValue(), rows.get(at));
                }
                registers(at, rows.get(at));
                syncs(at, rows.get(at));
                silent(at, rows.get(at));
                if (places != null) {
                    places.add(place(at, rows.get(at)));
                }
                restores(rows.get(at));
                set.addAll(rows.get(at).registers().keySet());
            }
            for (Map.Entry<Timer, Running> one : running.entrySet()) {
                collided(one.getKey(), one.getValue());
            }
            wrap(rows);
            breached();
            if (places == null && tune.table().repeat().isPresent()) {
                loop(rows, tune.table().repeat().getAsInt());
            }
            return said;
        }

        /** Goes through the rows of the loop once more, with what the last row
         *  leaves on each timer. Rules 1(a), 1(f) and 2 are reported where the
         *  first pass does not have the breach (6.3 step 7). The row numbers
         *  count on after the last row. */
        private void loop(List<Row> rows, int repeat) {
            ahead = rows.size() - repeat;
            for (int at = rows.size(); at < rows.size() + ahead; at++) {
                Row row = rows.get(at - ahead);
                begin(at, row);
                for (Map.Entry<Timer, Operation> one : Tunes.operations(row).entrySet()) {
                    kept.put(one.getKey(), kept.getOrDefault(one.getKey(), Kept.NONE)
                            .after(one.getValue()));
                    effect(at, one.getKey(), one.getValue(), row);
                }
                registers(at, row);
                syncs(at, row);
                restores(row);
            }
            running.forEach(this::collided);
        }

        /** Whether this breach is reported, one with the effect {@code runs}
         *  and a bit of {@link #broken}. In the loop one that the first pass
         *  has too is left out, and so is an effect with a warning of rule
         *  1(d). */
        private boolean reports(int at, Running runs, int bit) {
            if (ahead == 0) {
                broken[at] |= 1 << bit;
                return true;
            }
            return !runs.wrapped && (broken[at - ahead] >> bit & 1) == 0;
        }

        /** Begins a pending start where the effect before it has ended. This
         *  comes before the operations of the row (6.3 step 1). */
        private void begin(int at, Row row) {
            for (Timer timer : Timer.values()) {
                Effect start = pending.get(timer);
                if (start == null || runs(timer, at) != null) {
                    continue;
                }
                pending.remove(timer);
                starts(at, timer, start, row, true);
            }
        }

        /** Follows one operation, in the order of a frame. A change leaves
         *  the effect and a pending start as they are (6.3 step 2). A start
         *  without a valid source or target is skipped, since it has an error
         *  already. */
        private void effect(int at, Timer timer, Operation operation, Row row) {
            switch (operation) {
                case Start start -> {
                    Kept after = kept.getOrDefault(timer, Kept.NONE);
                    if (!Tunes.selects(tune, start.source()) || after.target().isEmpty()) {
                        return;
                    }
                    Effect effect = new Effect(start, after, after.target().get(),
                            Tunes.cut(tune, start));
                    Running runs = runs(timer, at);
                    if (start.deferred() && runs != null) {
                        // the running effect now plays to its end once, and
                        // then the start begins
                        Effect before = pending.get(timer);
                        if (before != null && places != null) {
                            List<Effect> effects = dropped.computeIfAbsent(timer,
                                    key -> new ArrayList<>());
                            if (effects.stream().noneMatch(before::writesAs)) {
                                effects.add(before);
                            }
                            runs.changed = true;
                            runs.until = Integer.MAX_VALUE;
                        }
                        if (!runs.changed) {
                            runs.until = Math.min(runs.until, until(at, runs.effect, false));
                        }
                        pending.put(timer, effect);
                        return;
                    }
                    pending.remove(timer);
                    starts(at, timer, effect, row, false);
                }
                case Change ignored -> {
                    // The estimated end is that of the rate and the cut at the
                    // start. A warning can rest on it after a change too, but
                    // Unheard cannot.
                    Running runs = runs(timer, at);
                    if (runs != null && places != null) {
                        runs.changed = true;
                        runs.until = Integer.MAX_VALUE;
                    }
                }
                case Stop ignored -> {
                    pending.remove(timer);
                    replaced.remove(timer);
                    dropped.remove(timer);
                    Running runs = running.remove(timer);
                    // Rule 3: a stop where no source ran on this timer is
                    // reported. Two stops are allowed: one of a source that
                    // has ended by the estimate (3(b)), and one on the repeat
                    // row, where a writer stops every effect so that the loop
                    // starts in the same way each time.
                    if (runs == null && ahead == 0 && !repeats(at)) {
                        say(at, timer, "stops an effect this timer has not started",
                                false);
                    }
                    if (runs != null) {
                        collided(timer, runs);
                    }
                }
            }
        }

        /** A restore stops the effect of its timer at the end of the frame,
         *  and drops a pending start (SPEC.md 4.7). */
        private void restores(Row row) {
            for (Timer timer : Tunes.restores(row)) {
                pending.remove(timer);
                replaced.remove(timer);
                dropped.remove(timer);
                Running runs = running.remove(timer);
                if (runs != null) {
                    collided(timer, runs);
                }
            }
        }

        /** Puts the effect on the timer from this row on, in place of the one
         *  before. {@code begun} is set where the start was pending. */
        private void starts(int at, Timer timer, Effect effect, Row row, boolean begun) {
            if (ahead == 0) {
                frame(at, timer, effect, row, begun);
            }
            shared(at, timer, effect.target(), row, begun);
            dropped.remove(timer);
            Running before = running.get(timer);
            if (!effect.start().deferred()) {
                replaced.remove(timer);
            } else if (before != null) {
                replaced.computeIfAbsent(timer, key -> EnumSet.noneOf(Register.class))
                        .addAll(written(before.target()));
            }
            if (before != null) {
                collided(timer, before);
            }
            Running runs = new Running(effect, at, until(at, effect, true), begun);
            // Without timerReset the first tick comes at the end of the period
            // before, so the source can end after the estimate, as with a
            // change.
            if (before != null && !effect.start().change().timerReset() && places != null) {
                runs.changed = true;
                runs.until = Integer.MAX_VALUE;
            }
            running.put(timer, runs);
        }

        /** Whether this is the repeat row. A writer stops every effect there,
         *  so that the loop starts in the same way each time. */
        private boolean repeats(int at) {
            return tune.table().repeat().isPresent()
                    && (tune.table().repeat().getAsInt() == at || again == at);
        }

        /** Rule 2: two effects write one register, so the order of their
         *  ticks decides the sound. It is reported for the row where the
         *  second one starts. In the loop an effect from an earlier row that
         *  this row ends is left out. */
        private void shared(int at, Timer timer, Target target, Row row, boolean begun) {
            List<Register> registers = written(target);
            for (Map.Entry<Timer, Running> one : running.entrySet()) {
                if (one.getKey() == timer || at >= one.getValue().until) {
                    continue;
                }
                Operation there = row.operations().get(one.getKey());
                if (ahead != 0 && one.getValue().from < at && (there instanceof Stop
                        || there instanceof Start start && !start.deferred())) {
                    continue;
                }
                Register register = registers.stream()
                        .filter(written(one.getValue().target())::contains)
                        .findFirst().orElse(null);
                if (register != null && reports(at, one.getValue(),
                        16 + 4 * timer.ordinal() + one.getKey().ordinal())) {
                    say(at, timer, "starts on " + register + ", where Timer "
                            + one.getKey() + " runs: rule 2 leaves the order of two"
                            + " timers writing one register to the writer",
                            one.getValue().reckoned() || begun);
                }
            }
        }

        /** Rule 1 at the end of the tune: an effect still runs when the tune
         *  repeats, so it goes on in the loop, where no row started it. Copy
         *  from frame is allowed, as in rule 1(e). */
        private void wrap(List<Row> rows) {
            if (tune.table().repeat().isEmpty()) {
                return;
            }
            int to = tune.table().repeat().getAsInt();
            int last = rows.size() - 1;
            for (Map.Entry<Timer, Running> one : running.entrySet()) {
                // rule 1(d): a change here stops the warning only where it
                // sets the rate or resets the timer; with a mapping or a cut
                // alone the effect from the pass before goes on
                Operation there = rows.get(to).operations().get(one.getKey());
                if (last >= one.getValue().until || there != null && !(there instanceof Change
                        change && change.prescaler().isEmpty() && change.count().isEmpty()
                        && !change.timerReset())
                        || one.getValue().effect.copies()) {
                    continue;
                }
                one.getValue().wrapped = true;
                said.add("the tune repeats to row " + to + ", and Timer " + one.getKey()
                        + " runs on " + written(one.getValue().target()).get(0) + " when its"
                        + " last row has played: the wrap resumes with the timer running from"
                        + " the pass before"
                        + (one.getValue().reckoned() ? RECKONED : ""));
            }
        }

        /** One warning for all rows that wrote a register of this effect. */
        private void collided(Timer timer, Running runs) {
            if (runs.collisions == 0) {
                return;
            }
            Register register = written(runs.target()).get(0);
            if (runs.collisions == 1) {
                say(runs.first, timer, "runs on " + register + ", and this row sets it",
                        runs.reckoned());
            } else {
                int from = runs.from < tune.table().rows().size() ? runs.from
                        : runs.from - ahead;
                said.add("rows " + (runs.first - ahead) + " to " + (runs.last - ahead)
                        + afterWrap() + ": Timer " + timer + " runs on " + register + " from row "
                        + from + ", and " + runs.collisions + " of them set it"
                        + (runs.reckoned() ? RECKONED : ""));
            }
            runs.collisions = 0;
            runs.first = -1;
        }

        /** Rule 4: before copy from frame starts on a register, a row must
         *  have set it, this one or an earlier one. Until then its frame
         *  value is 0 (SPEC.md 3.8.1). For a deferred start this is the first
         *  row after the switch (6.2(e)). */
        private void frame(int at, Timer timer, Effect effect, Row row, boolean begun) {
            if (!effect.copies()) {
                return;
            }
            for (Register register : written(effect.target())) {
                if (!set.contains(register) && !row.registers().containsKey(register)) {
                    say(at, timer, "starts copy from frame on " + Tunes.name(effect.target())
                            + " before a row sets " + register + ": its frame value is 0",
                            begun);
                }
            }
        }

        /** Rule 1: a row sets a register while an effect runs on it. The rows
         *  of one effect are collected and reported together, in
         *  {@link #collided}. With copy from frame the row is meant to set
         *  the register (rule 1(e)). */
        private void registers(int at, Row row) {
            for (Map.Entry<Timer, Running> one : running.entrySet()) {
                Running runs = one.getValue();
                if (at >= runs.until || runs.effect.copies()) {
                    continue;
                }
                if (written(runs.target()).stream().noneMatch(written ->
                        written != Register.R13 && row.registers().containsKey(written))) {
                    continue;
                }
                if (reports(at, runs, one.getKey().ordinal())) {
                    runs.collides(at);
                }
            }
        }

        /** Rule 1(f): a row syncs a voice while an effect runs on its period.
         *  The sync is then left to the effect (SPEC.md 3.9.3). This is so
         *  for any target with the period of the voice, and for copy from
         *  frame too. */
        private void syncs(int at, Row row) {
            for (Voice voice : Voice.values()) {
                if (!row.syncs().contains(voice)) {
                    continue;
                }
                List<Register> period = List.of(Chip.fine(voice), Chip.coarse(voice));
                for (Timer timer : Timer.values()) {
                    Running runs = runs(timer, at);
                    if (runs == null) {
                        continue;
                    }
                    Register register = written(runs.target()).stream()
                            .filter(period::contains).findFirst().orElse(null);
                    if (register != null && reports(at, runs,
                            4 + 3 * timer.ordinal() + voice.ordinal())) {
                        say(at, timer, "runs on " + register + ", and this row syncs voice "
                                + voice + ": the frame leaves the sync to the effect",
                                runs.reckoned());
                    }
                }
            }
        }

        /** Rule 5: this row sets the period of a silent tone or of silent
         *  noise, or an effect runs on it.
         *
         *  <p>The value of R7 to R10 is unknown until a row sets it, from
         *  row 0 and again from the repeat row, and from an effect on it until
         *  the first row after that (rule 5(c)). */
        private void silent(int at, Row row) {
            boolean exempt = at == 0 || repeats(at);
            if (exempt) {
                silences.clear();
            }
            for (Register register : SILENCING) {
                Integer value = row.registers().get(register);
                if (value != null) {
                    // An effect that is still on the register here has run
                    // out by the estimate, and one that a deferred start has
                    // replaced has ended by it.
                    silences.put(register, new Silence(silenced(register, value),
                            running.values().stream().anyMatch(
                                    runs -> written(runs.target()).contains(register))
                            || replaced.values().stream().anyMatch(
                                    one -> one.contains(register))));
                }
            }
            for (Running runs : running.values()) {
                if (at < runs.until) {
                    silences.keySet().removeAll(written(runs.target()));
                }
            }
            for (Effect effect : pending.values()) {
                silences.keySet().removeAll(written(effect.target()));
            }
            for (List<Effect> effects : dropped.values()) {
                for (Effect effect : effects) {
                    silences.keySet().removeAll(written(effect.target()));
                }
            }
            // The last row of a tune that plays once is exempt too.
            if (exempt || tune.table().repeat().isEmpty()
                    && at == tune.table().rows().size() - 1) {
                return;
            }
            int silent = 0;
            int certain = 0;
            for (Silence one : silences.values()) {
                silent |= one.inputs();
                certain |= one.reckoned() ? 0 : one.inputs();
            }
            for (int period = 0; period < PERIODS.size(); period++) {
                int inputs = INPUTS[period];
                if ((silent & inputs) == inputs && (period == NOISE
                        || !row.syncs().contains(Voice.values()[period]))) {
                    breaks(at, row, period, (certain & inputs) != inputs);
                }
            }
        }

        /** What this row does with each period. */
        private Place[] place(int at, Row row) {
            int silent = 0;
            for (Silence one : silences.values()) {
                silent |= one.inputs();
            }
            Place[] out = new Place[PERIODS.size()];
            for (int period = 0; period < out.length; period++) {
                int inputs = INPUTS[period];
                if (used(at, PERIODS.get(period))) {
                    out[period] = copied(at, PERIODS.get(period)) ? Place.COPIES : Place.USES;
                } else if ((silent & inputs) != inputs || at == 0 || repeats(at)
                        || period != NOISE && row.syncs().contains(Voice.values()[period])) {
                    out[period] = Place.KEEPS;
                } else if (tune.table().repeat().isEmpty()
                        && at == tune.table().rows().size() - 1) {
                    out[period] = Place.ENDS;
                } else {
                    out[period] = Place.LEAVES;
                }
            }
            return out;
        }

        /** Whether an effect runs on one of the registers, or waits to start
         *  on it. */
        private boolean used(int at, List<Register> registers) {
            return effects(at).stream().anyMatch(
                    one -> !Collections.disjoint(written(one.target()), registers));
        }

        /** Whether copy from frame runs on one of the registers, or waits to
         *  start on it. The value of the row then comes at the first tick
         *  (SPEC.md 3.8.3). */
        private boolean copied(int at, List<Register> registers) {
            return effects(at).stream().anyMatch(one -> one.copies()
                    && !Collections.disjoint(written(one.target()), registers));
        }

        /** The effects that run in this row or wait to start, and the pending
         *  starts that a later one replaced. */
        private List<Effect> effects(int at) {
            List<Effect> out = new ArrayList<>(pending.values());
            for (Timer timer : Timer.values()) {
                Running runs = runs(timer, at);
                if (runs != null) {
                    out.add(runs.effect);
                }
            }
            dropped.values().forEach(out::addAll);
            return out;
        }

        /** The inputs of the mixer that this value silences: the bits of R7,
         *  or the tone and the noise of a voice whose volume is 0. */
        private static int silenced(Register register, int value) {
            if (register == Register.R7) {
                return value;
            }
            int voice = Chip.number(register) - Chip.number(Register.R8);
            return value == 0 ? 0b001001 << voice : 0;
        }

        /** Counts this row for a silent period where the row sets it, and for
         *  each timer that runs on it. */
        private void breaks(int at, Row row, int period, boolean reckoned) {
            List<Register> registers = PERIODS.get(period);
            if (registers.stream().anyMatch(row.registers()::containsKey)) {
                breach(at, period, 0, registers.get(0), reckoned);
            }
            for (Timer timer : Timer.values()) {
                Running runs = runs(timer, at);
                Register register = runs == null ? null : written(runs.target()).stream()
                        .filter(registers::contains).findFirst().orElse(null);
                if (runs != null && register != null) {
                    breach(at, period, 1 + timer.ordinal(), register,
                            reckoned || runs.reckoned());
                }
            }
        }

        private void breach(int at, int period, int by, Register register, boolean reckoned) {
            Breaches one = breaches.computeIfAbsent(SETTERS * period + by,
                    key -> new Breaches(at, register));
            one.last = at;
            one.rows++;
            one.reckoned |= reckoned;
        }

        /** Reports the breaches of rule 5: for each period one warning for
         *  all rows that set it, and one for each timer. */
        private void breached() {
            breaches.forEach((key, one) -> {
                int period = key / SETTERS;
                int by = key % SETTERS;
                said.add((one.rows == 1 ? "row " + one.first
                        : "rows " + one.first + " to " + one.last) + ": "
                        + (by == 0 ? sets(one, period)
                        : runs(one, period, Timer.values()[by - 1]))
                        + (one.reckoned ? RECKONED : ""));
            });
        }

        private static String sets(Breaches one, int period) {
            String rows = one.rows == 1 ? "this row sets" : one.rows + " of them set";
            return period == NOISE
                    ? rows + " the noise period while each voice has volume 0 or its noise off"
                    : rows + " the tone period of voice " + Voice.values()[period]
                            + " while it has volume 0 or its tone off";
        }

        private static String runs(Breaches one, int period, Timer timer) {
            return "Timer " + timer + " runs on " + one.register
                    + (one.rows == 1 ? "" : " in " + one.rows + " of them")
                    + (period == NOISE ? " while each voice has volume 0 or its noise off"
                    : " while voice " + Voice.values()[period]
                            + " has volume 0 or its tone off");
        }

        /** The effect that runs on this timer at this row, or null where the
         *  timer is idle. */
        private @Nullable Running runs(Timer timer, int at) {
            Running runs = running.get(timer);
            return runs != null && at < runs.until ? runs : null;
        }

        /** The row on which an effect that starts at row {@code at} ends
         *  (6.4). An effect without a rate has no end; it is an error
         *  already. A source that repeats, copy from frame included, has no
         *  end where {@code repeating} is set. Otherwise this is the end of
         *  its first pass, for a deferred start that waits for it. */
        private int until(int at, Effect effect, boolean repeating) {
            if (repeating && Tunes.repeats(tune, effect.start().source())
                    || effect.kept().prescaler().isEmpty()
                    || effect.kept().count().isEmpty()) {
                return Integer.MAX_VALUE;
            }
            return at + Chip.frames(Tunes.size(effect.cut()),
                    effect.kept().prescaler().get(), effect.kept().count().getAsInt(),
                    tune.rate());
        }

        private List<Register> written(Target target) {
            return Tunes.registers(target);
        }

        private void say(int at, Timer timer, String what, boolean reckoned) {
            said.add("row " + (at - ahead) + afterWrap() + ": Timer " + timer + " " + what
                    + (reckoned ? RECKONED : ""));
        }

        /** What a warning has after its rows in the loop. */
        private String afterWrap() {
            return ahead == 0 ? "" : ", after the wrap";
        }
    }

    /** Returns {@code multi} where it has no errors.
     *
     *  @throws IllegalArgumentException with all errors */
    public static Multi must(Multi multi) {
        List<String> said = of(multi);
        if (!said.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", said));
        }
        return multi;
    }

    /** Returns {@code tune} where it has no errors.
     *
     *  @throws IllegalArgumentException with all errors */
    public static Tune must(Tune tune) {
        List<String> said = of(tune);
        if (!said.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", said));
        }
        return tune;
    }
}
