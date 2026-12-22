package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import org.jspecify.annotations.Nullable;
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
 * The rules a structure must satisfy for a player to play it, read off the
 * structure rather than stored in it.
 *
 * <p>Every function reports every fault rather than throwing at the first,
 * so one call reports every fault a writer must correct. {@link #must} is
 * the inverse, for a caller that stops at the first.
 *
 * <p>A structure is bound by the two chips and the music: what fits a
 * register and what a timer counts. A start selects its source and a
 * mapping its transformations by number, so a number outside the lists of
 * the tune, and a source of another width than its target writes, are
 * conditions here (SPEC.md 1.11). What a form can write belongs to that
 * form, and no limit of one appears here.
 *
 * <p>{@link #writing} is the other half: the rules of SPEC.md 6 read
 * across rows rather than within one, and a tune that breaks one of them
 * plays, but not as written, rather than failing to play.
 */
public final class Check {

    private Check() {
    }

    /** What is wrong with {@code multi}, or an empty list. */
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

    /** What is wrong with {@code tune}, or an empty list, in the order of
     *  SPEC.md 1.12: the rate, the table, the transformations, then the
     *  rows. The lines of a transformation are prefixed with its number
     *  and its name, the name through {@link #named}. */
    public static List<String> of(Tune tune) {
        return of(tune, new Work());
    }

    /** What a tune check reads, counted for a test of its cost: the rows of
     *  the tune read for starts, the starts read, and the source rows read
     *  through the mapping of a change. */
    static final class Work {
        int rows;
        int starts;
        int sources;
    }

    /** {@link #of(Tune)}, counting what it reads in {@code work}. The starts
     *  on a timer are read once, at the first change on it with a mapping
     *  or a cut, and each mapping and each cut once a timer. */
    static List<String> of(Tune tune, Work work) {
        List<String> said = new ArrayList<>();
        if (tune.rate() < 1) {
            said.add("a rate of " + tune.rate() + ": a player is called at least once a"
                    + " second");
        }
        said.addAll(table(tune.table(), "the tune"));
        List<Transformation> transformations = tune.transformations();
        for (int at = 0; at < transformations.size(); at++) {
            for (String one : of(transformations.get(at))) {
                said.add("transformation " + (at + 1) + ", "
                        + named(transformations.get(at).name()) + ": " + one);
            }
        }
        // the mapping and the cut of a change are read against every start on
        // its timer, at any row; the values a timer keeps are read in row
        // order from row 0 (SPEC.md 1.11)
        List<Row> rows = tune.table().rows();
        List<Map<Timer, Kept>> kept = Tunes.kept(rows);
        Changes starts = new Changes(tune, kept);
        // the host has each explicit timer before row 0, and the claims and
        // the restores of the rows move it, read in row order (SPEC.md 1.11)
        Set<Timer> explicit = Tunes.explicit(tune);
        Set<Timer> claimed = EnumSet.noneOf(Timer.class);
        List<Set<Timer>> before = new ArrayList<>();
        for (int at = 0; at < rows.size(); at++) {
            before.add(EnumSet.copyOf(claimed));
            List<String> row = of(starts, rows.get(at), kept.get(at), work);
            row.addAll(ownership(rows.get(at), explicit, claimed));
            for (String one : row) {
                said.add("row " + at + ": " + one);
            }
        }
        OptionalInt repeat = tune.table().repeat();
        if (repeat.isPresent() && repeat.getAsInt() >= 0 && repeat.getAsInt() < rows.size()) {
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

    /** What is wrong with the claims, the operations and the restores of
     *  one row on the explicit timers, SPEC.md 1.12 item 2.4.4: {@code
     *  claimed} the explicit timers the tune has before the row, which this
     *  sets to those it has after the row. A timer the row claims is the
     *  tune's for the frame of the row, and one it restores the host's
     *  after it (4.7). */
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

    /** What is wrong with one row, or an empty list: its registers, its
     *  operation on each timer, {@code starts} the starts of the tune on
     *  each timer and {@code kept} the values each timer keeps after the
     *  row, then the sync lengths it sets. A voice keeps the length a row
     *  sets, so a length outside 1 to 16 is the line of the row that sets
     *  it. */
    private static List<String> of(Changes starts, Row row, Map<Timer, Kept> kept,
                                   Work work) {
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
                    kept.getOrDefault(one.getKey(), Kept.NONE), work)) {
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

    /** What is wrong with one row's operation on the effect of a timer, or
     *  an empty list, in the order of SPEC.md 1.12 item 2.4.2. {@code kept}
     *  is the values the timer keeps after the row: their target is the
     *  target of a start, their prescaler and their count the rate of a
     *  start and of a change with a prescaler or a count, and their parts
     *  the parts a start reads its source through. The mapping and the cut
     *  of a change are read against the starts on its timer in {@code
     *  starts}. */
    private static List<String> of(Changes starts, Timer timer, Operation effect,
                                   Kept kept, Work work) {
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
                said.addAll(rated(start.change(), kept));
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
                // a change of the mapping or the cut alone leaves the rate as
                // it was, and its line is the line of the row that set it
                if (change.prescaler().isPresent() || change.count().isPresent()) {
                    said.addAll(rated(change, kept));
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

    /** The count of {@code change} where it has one, then the rate of the
     *  prescaler and the count {@code kept}, where the timer keeps both
     *  (SPEC.md 1.11). */
    private static List<String> rated(Change change, Kept kept) {
        List<String> said = new ArrayList<>();
        change.count().ifPresent(count -> said.addAll(count(count)));
        if (kept.prescaler().isPresent() && kept.count().isPresent()) {
            said.addAll(rate(kept.prescaler().get(), kept.count().getAsInt()));
        }
        return said;
    }

    /** The line of each part of the mapping of {@code change} outside 0 to
     *  the transformations of the tune, in register order (SPEC.md 1.11,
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

    /** What is wrong with the cut of a start against its source of {@code
     *  rows} rows, or an empty list: the first row outside the source, the
     *  last row outside it, and a last row below the first. Each rests on
     *  the row count, so a source of no rows has none of them (SPEC.md
     *  1.12). Copy from frame is a source of one row (SPEC.md 3.8.4). */
    private static List<String> cut(Cut cut, int rows) {
        if (rows == 0) {
            return List.of();
        }
        List<String> said = new ArrayList<>(within(cut, rows));
        said.addAll(ordered(cut));
        return said;
    }

    /** The lines of a cut whose first or last row is outside the rows of a
     *  source of {@code rows} rows, 1 or more (SPEC.md 3.7.1). */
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

    /** The line of a cut whose last row is below its first, or an empty
     *  list (SPEC.md 3.7.1). */
    private static List<String> ordered(Cut cut) {
        if (cut.last() < cut.first()) {
            return List.of("a cut of rows " + cut.first() + " to " + cut.last()
                    + ": a cut ends at or after the row it begins at");
        }
        return List.of();
    }

    /** The line of a change of the cut whose first row is below 0, or an
     *  empty list. The rows of each source are read apart from it, and a
     *  timer of no start has no source to read (SPEC.md 1.12). */
    private static List<String> begins(Cut cut) {
        if (cut.first() < 0) {
            return List.of("a cut of rows " + cut.first() + " to " + cut.last()
                    + ": a cut begins at row 0 or after it");
        }
        return List.of();
    }

    /** What is wrong with a transformation, or an empty list: the number
     *  of its entries where it is outside 1 to 256, then each entry outside
     *  a byte in key order. */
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

    /** The most entries of a transformation, so that a key is a byte
     *  (SPEC.md 3.6.1, 3.6.5). */
    private static final int MOST_ENTRIES = 256;

    /** The most an entry of a transformation is, the most of a byte
     *  (SPEC.md 3.6.1). */
    private static final int MOST_ENTRY = 255;

    /** The most values a row of a source has (SPEC.md 1.8). */
    private static final int MOST_VALUES = 3;

    /** Whether a transformation has 1 to 256 entries, so that it has a
     *  last key, the number of its entries less one (SPEC.md 3.6.1). */
    private static boolean sized(Transformation transformation) {
        int entries = transformation.entries().size();
        return entries >= 1 && entries <= MOST_ENTRIES;
    }

    /** The last key of a transformation of 1 to 256 entries: its keys are
     *  0 to this (SPEC.md 3.6.1). */
    private static int lastKey(Transformation transformation) {
        return transformation.entries().size() - 1;
    }

    /** The transformation a part selects, or null for the identity and for
     *  a number outside the transformations of the tune, which a check
     *  reports as the line of the mapping and reads no value through. */
    private static @Nullable Transformation through(Tune tune, int part) {
        return part >= 1 && part <= tune.transformations().size()
                ? tune.transformations().get(part - 1) : null;
    }

    /** The line of value {@code value} of row {@code at} of a source on
     *  {@code target}, above the last key of the transformation it is
     *  read through, or of copy from frame where {@code copy} is set: row
     *  {@code at} of the tune sets register {@code i} of the target to it
     *  (SPEC.md 3.8.4). */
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

    /** One row a check reads of the source of a start: its number, and its
     *  values, value i null where the row leaves it out. */
    private record Read(int at, List<@Nullable Integer> values) {
    }

    /** The rows a check reads of source {@code number} of the tune on
     *  {@code target}: each row of its table, or of copy from frame each row
     *  of the tune that sets a register of the target to a value 0 to its
     *  most, value i null where that row leaves register i unset (SPEC.md
     *  3.8.4). */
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
     * What is wrong with a source apart from a target, or an empty list:
     * its table, a row of a number of values outside 1 to 3, rows of two
     * numbers of values, then each value below 0 in row order. The values
     * against a register and a transformation rest on the start that runs
     * it, and the tune check reads those.
     */
    public static List<String> of(Source source) {
        List<String> said = new ArrayList<>(table(source.table(), "the source"));
        said.addAll(widths(source));
        said.addAll(below(source));
        return said;
    }

    /** The lines of the widths of the rows of a source: the first row of a
     *  number of values outside 1 to 3, then the first row of another number
     *  than row 0 (SPEC.md 1.11). */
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

    /** The line of each value of a source below 0, in row order. */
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

    /** The lines of the widths of a source of a start on {@code target}:
     *  those of the source, then the line of a row 0 of another number of
     *  values than the target writes (SPEC.md 1.11). */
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
     * What is wrong with the source of a start on {@code target}, the target
     * the timer keeps after its row, read through the parts {@code kept}
     * for the registers of that target: the table of the source, its
     * widths, its values below 0; where its rows have the values the target
     * writes, values above the register's most through the identity and
     * keys above the last key of a transformation, then values mapped
     * through a transformation above the register's most; then its cut
     * (SPEC.md 1.12 item 2.4.2.4).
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
     * Reports mapped values above their target register limits, in
     * source-row and value order, {@code parts} the part of each register
     * of the target. Skip lookups with an invalid entry count, key or
     * selected entry, and parts outside the transformations of the tune
     * (SPEC.md 1.12).
     *
     * <p>For the mapping of a change, also check identity values and
     * report keys outside the lookup table here. A start checks those
     * before this pass.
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

    /** The starts of a tune that the mappings and the cuts of its changes
     *  are read against, the starts on a timer read at the first change on
     *  it with a mapping or a cut. A timer without one has its starts left
     *  unread. */
    private static final class Changes {

        final Tune tune;
        private final List<Map<Timer, Kept>> kept;
        private final Map<Timer, Starts> timers = new EnumMap<>(Timer.class);

        /** The starts of {@code tune}, {@code kept} the values each timer
         *  keeps after each row. */
        Changes(Tune tune, List<Map<Timer, Kept>> kept) {
            this.tune = tune;
            this.kept = kept;
        }

        /** The starts on {@code timer}, read in one pass over the rows at the
         *  first call for it. */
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

    /** One start a change is read against: its row, its source, the target
     *  and the parts the timer keeps after its row, and whether the rows of
     *  its source have the values its target writes. */
    private record Begun(int row, int source, Target target, Kept kept, boolean fits) {
    }

    /**
     * The starts on one timer of a tune, read once for every change on it
     * with a mapping or a cut: each start whose source the tune has and whose
     * timer keeps a target after its row, in row order. {@code mappings}
     * maps each mapping read against them to its lines, and {@code cuts}
     * each cut.
     */
    private static final class Starts {

        private final Tune tune;
        private final List<Begun> begun = new ArrayList<>();
        private final Map<Map<Register, Integer>, List<String>> mappings = new HashMap<>();
        private final Map<Cut, List<String>> cuts = new HashMap<>();

        Starts(Tune tune) {
            this.tune = tune;
        }

        /** Reads a start at {@code row}, {@code kept} the values its timer
         *  keeps after the row. A start of a source outside the tune, or of
         *  no target, is left out: a check reads no source of it (SPEC.md
         *  1.12). */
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
         * What is wrong with a change of the cut to {@code cut} on this
         * timer: a first row below 0, a last row below the first, then for
         * each source a start on the timer runs, in first-start order, the
         * first row and the last row outside its rows, prefixed {@code start
         * of row S: } (SPEC.md 1.12). A source of no rows has those lines
         * left out. Equal cuts have equal lines, so each is read once.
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

        /** What is wrong with a change of the mapping to {@code mapping} on
         *  this timer. Equal mappings have equal lines, so each is read
         *  once. */
        List<String> ofMapping(Map<Register, Integer> mapping, Work work) {
            List<String> said = mappings.get(mapping);
            if (said == null) {
                said = read(mapping, work);
                mappings.put(Map.copyOf(mapping), said);
            }
            return said;
        }

        /**
         * Checks this mapping against every start on the timer, including
         * earlier and later starts: each start's source on the target its
         * timer keeps after its row, through the part of the mapping for
         * each register of the target it lists and the part the timer keeps
         * at that start for the others. A source, a target and parts are
         * read once, at their first start in row order, its errors prefixed
         * {@code start of row S: }, keys and mapped values in source-row and
         * value order (SPEC.md 1.12). A start whose source has other values
         * a row than its target writes is left out.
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

    /** The name of a source or of a transformation, or the text of the
     *  CSV emitter's line, in a reported line: each line feed as the two
     *  characters {@code \n} and each carriage return as {@code \r}, so a
     *  line with such a text in it is one line (SPEC.md 1.12, json.md 8.1,
     *  csv.md 5.1, 5.4). The check, the readers of both forms and the CSV
     *  emitter write every such text through this. */
    public static String named(String name) {
        return name.replace("\n", "\\n").replace("\r", "\\r");
    }

    /** What a rate must satisfy: a 68000 services the ticks it comes to.
     *  The count is read first, since a count outside the register makes
     *  no rate. */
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

    /** The line of a tune of {@code rows} rows, more than a tune has
     *  (SPEC.md 1.11). A reader reports it before it builds the rows
     *  (json.md 8.1, csv.md 5.1). */
    static String tooManyRows(int rows) {
        return "the tune has " + rows + " rows, and a tune has 1 to " + Tunes.MOST_ROWS;
    }

    private static List<String> table(Table<?> table, String what) {
        List<String> said = new ArrayList<>();
        if (table.rows().isEmpty()) {
            said.add(what + " has no rows: a clock reads one");
        }
        if (table.rows().size() > Tunes.MOST_ROWS) {
            said.add(tooManyRows(table.rows().size()));
        }
        if (table.repeat().isPresent() && (table.repeat().getAsInt() < 0
                || table.repeat().getAsInt() >= table.rows().size())) {
            said.add(what + " has " + table.rows().size() + " rows and repeats to row "
                    + table.repeat().getAsInt());
        }
        return said;
    }

    /**
     * The rules of SPEC.md 6, read across the tune's rows. A tune that
     * breaks one of them plays, but not as written.
     *
     * <p>A source that plays once has a start in the rows and no end, so
     * its duration is reckoned from its rate ({@link Chip#frames}). Every
     * reading resting on that reckoning is reported as such.
     */
    public static List<String> writing(Tune tune) {
        return new Writing(tune).run();
    }

    /** The effect of a start: the start, with the values the timer keeps
     *  after its row, the target among them, and the cut of the start, fixed
     *  at its row (SPEC.md 1.7). A pending start keeps these while a change
     *  sets the running effect. */
    private record Effect(Start start, Kept kept, Target target, Cut cut) {

        /** Whether the source of the effect is copy from frame. */
        boolean copies() {
            return start.source() == Tunes.FRAME;
        }
    }

    /** What one timer runs: the effect, the row it begins on, the row its
     *  source ends on, and the rows that set the target's register while it
     *  ran. */
    private static final class Running {

        private final Effect effect;
        private final int from;
        private int until;
        private final boolean begun;
        private int first = -1;
        private int last = -1;
        private int collisions;

        /** {@code begun} is set where the effect begins at a row reckoned
         *  for the end of the one before it, a deferred start's. */
        Running(Effect effect, int from, int until, boolean begun) {
            this.effect = effect;
            this.from = from;
            this.until = until;
            this.begun = begun;
        }

        Target target() {
            return effect.target();
        }

        /** Whether a reading of this run rests on the reckoning: its end is
         *  reckoned, or its first row is (6.3). */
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

    /** What a reading rests on where the source is one that plays once:
     *  its end is reckoned from its rate rather than read off a row. */
    private static final String RECKONED = ", which rests on how long a source that plays"
            + " once runs, reckoned from its rate";

    /** A walk over a tune's rows, with what each timer runs at every
     *  row and the values each timer keeps. */
    private static final class Writing {

        private final Tune tune;
        private final List<String> said = new ArrayList<>();
        private final Map<Timer, Running> running = new EnumMap<>(Timer.class);
        private final Map<Timer, Effect> pending = new EnumMap<>(Timer.class);
        private final Map<Timer, Kept> kept = new EnumMap<>(Timer.class);
        // the registers the rows before this one set, which rule 4 reads
        private final Set<Register> set = EnumSet.noneOf(Register.class);

        Writing(Tune tune) {
            this.tune = tune;
        }

        List<String> run() {
            List<Row> rows = tune.table().rows();
            for (int at = 0; at < rows.size(); at++) {
                begin(at);
                Map<Timer, Operation> here = Tunes.operations(rows.get(at));
                for (Map.Entry<Timer, Operation> one : here.entrySet()) {
                    kept.put(one.getKey(), kept.getOrDefault(one.getKey(), Kept.NONE)
                            .after(one.getValue()));
                    effect(at, one.getKey(), one.getValue(), rows.get(at));
                }
                registers(at, rows.get(at));
                syncs(at, rows.get(at));
                restores(rows.get(at));
                set.addAll(rows.get(at).registers().keySet());
            }
            for (Map.Entry<Timer, Running> one : running.entrySet()) {
                collided(one.getKey(), one.getValue());
            }
            wrap(rows);
            return said;
        }

        /** A pending start begins at the row the effect before it has run
         *  out by, ahead of the row's operations (6.3 step 1). */
        private void begin(int at) {
            for (Timer timer : Timer.values()) {
                Effect start = pending.get(timer);
                if (start == null || runs(timer, at) != null) {
                    continue;
                }
                pending.remove(timer);
                starts(at, timer, start, true);
            }
        }

        /** The operations come first, in the order a frame performs them. A
         *  change leaves the effect, its run and a pending start as they
         *  were (6.3 step 2). A start of a source outside the tune, or of no
         *  target, is an error of the structure, and the walk leaves it
         *  out. */
        private void effect(int at, Timer timer, Operation operation, Row row) {
            switch (operation) {
                case Start start -> {
                    Kept after = kept.getOrDefault(timer, Kept.NONE);
                    if (!Tunes.selects(tune, start.source()) || after.target().isEmpty()) {
                        return;
                    }
                    Effect effect = new Effect(start, after, after.target().get(),
                            Tunes.cut(tune, start));
                    frame(at, timer, effect, row);
                    Running runs = runs(timer, at);
                    if (start.deferred() && runs != null) {
                        // the effect plays its source once from here, and
                        // the start follows it
                        runs.until = Math.min(runs.until, until(at, runs.effect, false));
                        pending.put(timer, effect);
                        return;
                    }
                    pending.remove(timer);
                    starts(at, timer, effect, false);
                }
                case Change ignored -> {
                }
                case Stop ignored -> {
                    pending.remove(timer);
                    Running runs = running.remove(timer);
                    // A stop of a source that has run out by the reckoning
                    // is within rule 3 (3(b)), and the row a tune repeats
                    // to stops every effect so that the wrap resumes from
                    // a known setting. Neither is a slip. A stop where
                    // this timer has run no source is one.
                    if (runs == null && !repeats(at)) {
                        say(at, timer, "stops an effect this timer has not started",
                                false);
                    }
                    if (runs != null) {
                        collided(timer, runs);
                    }
                }
            }
        }

        /** A restore stops the timer after the registers of its row, and
         *  discards the start pending on it (SPEC.md 4.7): the effect has
         *  run at step 4 of the frame, and ends after it. */
        private void restores(Row row) {
            for (Timer timer : Tunes.restores(row)) {
                pending.remove(timer);
                Running runs = running.remove(timer);
                if (runs != null) {
                    collided(timer, runs);
                }
            }
        }

        /** The effect of a start in the model from this row, replacing the
         *  one before it; {@code begun} where a pending start begins at a
         *  reckoned row. */
        private void starts(int at, Timer timer, Effect effect, boolean begun) {
            shared(at, timer, effect.target(), begun);
            Running before = running.get(timer);
            if (before != null) {
                collided(timer, before);
            }
            running.put(timer, new Running(effect, at, until(at, effect, true), begun));
        }

        /** Whether this is the row the tune repeats to, where a writer
         *  stops every effect so that the wrap resumes from a known
         *  setting. */
        private boolean repeats(int at) {
            return tune.table().repeat().isPresent()
                    && tune.table().repeat().getAsInt() == at;
        }

        /** Rule 2: where two timers write one register, the writer fixes
         *  the order. The rule is the writer's to settle, and the row
         *  where the second starts is where it arises. */
        private void shared(int at, Timer timer, Target target, boolean begun) {
            List<Register> registers = written(target);
            for (Map.Entry<Timer, Running> one : running.entrySet()) {
                if (one.getKey() == timer || at >= one.getValue().until) {
                    continue;
                }
                Register register = registers.stream()
                        .filter(written(one.getValue().target())::contains)
                        .findFirst().orElse(null);
                if (register != null) {
                    say(at, timer, "starts on " + register + ", where Timer "
                            + one.getKey() + " runs: rule 2 leaves the order of two"
                            + " timers writing one register to the writer",
                            one.getValue().reckoned() || begun);
                }
            }
        }

        /** Rule 1 at the wrap: an effect running when the last row has
         *  played runs on through the row the tune repeats to, which no
         *  row of the next pass started. Copy from frame reads the rows,
         *  which rule 1(e) excludes. */
        private void wrap(List<Row> rows) {
            if (tune.table().repeat().isEmpty()) {
                return;
            }
            int to = tune.table().repeat().getAsInt();
            int last = rows.size() - 1;
            for (Map.Entry<Timer, Running> one : running.entrySet()) {
                // a change at the repeat row with no prescaler, no count and
                // timerReset clear leaves the effect running from the pass
                // before, as a row that leaves the timer alone does; one with
                // any of them writes the timer, as a start and a stop do (1(d))
                Operation there = rows.get(to).operations().get(one.getKey());
                if (last >= one.getValue().until || there != null && !(there instanceof Change
                        change && change.prescaler().isEmpty() && change.count().isEmpty()
                        && !change.timerReset())
                        || one.getValue().effect.copies()) {
                    continue;
                }
                said.add("the tune repeats to row " + to + ", and Timer " + one.getKey()
                        + " runs on " + written(one.getValue().target()).get(0) + " when its"
                        + " last row has played: the wrap resumes with the timer running from"
                        + " the pass before"
                        + (one.getValue().reckoned() ? RECKONED : ""));
            }
        }

        /** One run of an effect, with the rows that set its register
         *  reported as one line. */
        private void collided(Timer timer, Running runs) {
            if (runs.collisions == 0) {
                return;
            }
            Register register = written(runs.target()).get(0);
            if (runs.collisions == 1) {
                say(runs.first, timer, "runs on " + register + ", and this row sets it",
                        runs.reckoned());
                runs.collisions = 0;
                return;
            }
            said.add("rows " + runs.first + " to " + runs.last + ": Timer " + timer
                    + " runs on " + register + " from row " + runs.from + ", and "
                    + runs.collisions + " of them set it"
                    + (runs.reckoned() ? RECKONED : ""));
            runs.collisions = 0;
        }

        /** Rule 4: a start of copy from frame follows a row that sets each
         *  register its target writes, this row or one before it. Before
         *  the first such row the frame value of a register is 0 (SPEC.md
         *  3.8.1). */
        private void frame(int at, Timer timer, Effect effect, Row row) {
            if (!effect.copies()) {
                return;
            }
            for (Register register : written(effect.target())) {
                if (!set.contains(register) && !row.registers().containsKey(register)) {
                    say(at, timer, "starts copy from frame on " + Tunes.name(effect.target())
                            + " before a row sets " + register + ": its frame value is 0",
                            false);
                }
            }
        }

        /** Rule 1: while an effect runs on a register, a row does not set
         *  that register. The rows of one run are reported as one line
         *  ({@link #collided}), since a run of a hundred rows is one
         *  fault and not a hundred. The rows set the registers of copy
         *  from frame, which rule 1(e) excludes. */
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
                runs.collides(at);
            }
        }

        /** Rule 1(f): a row that syncs a voice while an effect runs on a
         *  register of the voice's period at step 4, copy from frame
         *  included, leaves that sync to the effect (SPEC.md 3.9.3). The
         *  effect runs on a target of any kind that writes the period, a
         *  tone target and a voice target with {@code sync} set among
         *  them. */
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
                    if (register != null) {
                        say(at, timer, "runs on " + register + ", and this row syncs voice "
                                + voice + ": the frame leaves the sync to the effect",
                                runs.reckoned());
                    }
                }
            }
        }

        /** What this timer runs at this row, or null where it is idle. */
        private @Nullable Running runs(Timer timer, int at) {
            Running runs = running.get(timer);
            return runs != null && at < runs.until ? runs : null;
        }

        /** The row the source of {@code effect} ends on from row {@code at},
         *  or no row where it repeats, as copy from frame does, and where
         *  {@code repeating} is set; a source that plays once is reckoned at
         *  the prescaler and the count of the effect (6.4). A structure
         *  without either is outside the check, and its source runs on. */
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
            said.add("row " + at + ": Timer " + timer + " " + what
                    + (reckoned ? RECKONED : ""));
        }
    }

    /** {@code multi} itself, where the check finds no fault.
     *
     * @throws IllegalArgumentException reporting everything that is
     */
    public static Multi must(Multi multi) {
        List<String> said = of(multi);
        if (!said.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", said));
        }
        return multi;
    }

    /** {@code tune} itself, where the check finds no fault.
     *
     * @throws IllegalArgumentException reporting everything that is
     */
    public static Tune must(Tune tune) {
        List<String> said = of(tune);
        if (!said.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", said));
        }
        return tune;
    }
}
