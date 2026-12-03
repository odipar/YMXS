package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import org.ymxs.Tunes.Kept;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * The record of SPEC.md 7: the figures of a tune once, then one line a
 * frame. A recorder here reads the structure rather than the chip, since
 * the registers of a frame's line are those the row sets (7.4).
 *
 * <p>The recorder performs the frames and keeps the values each timer
 * keeps and the sync length of each voice through every pass, so a start
 * records the target, the prescaler, the count and the parts its timer
 * keeps after its row, and a frame the length of each voice after its row
 * (SPEC.md 1.6, 1.7, 7.4).
 *
 * <p>{@link RecordTest} reads the example of 7.6 against it and the
 * conformance kit is written by it, so the clause, the example and the kit
 * move together.
 */
final class Record {

    private Record() {}

    /** The first line of the record (7.3). */
    static String first(Tune tune) {
        StringJoiner timers = new StringJoiner(",", "[", "]");
        for (Timer timer : Tunes.timers(tune)) {
            timers.add('"' + timer.name() + '"');
        }
        StringJoiner sources = new StringJoiner(",", "[", "]");
        for (Source source : tune.sources()) {
            // one list, the values of row 0 then those of row 1 and so on,
            // which a source of one value a row reads as a value a row (7.3)
            StringJoiner values = new StringJoiner(",", "[", "]");
            for (List<Integer> row : source.table().rows()) {
                for (int value : row) {
                    values.add(String.valueOf(value));
                }
            }
            var repeat = source.table().repeat();
            sources.add("{\"rows\":" + values + ",\"repeat\":"
                    + (repeat.isPresent() ? String.valueOf(repeat.getAsInt()) : "null")
                    + "}");
        }
        // each transformation the list of its entries in key order (7.3)
        StringJoiner transformations = new StringJoiner(",", "[", "]");
        for (Transformation transformation : tune.transformations()) {
            StringJoiner entries = new StringJoiner(",", "[", "]");
            for (int entry : transformation.entries()) {
                entries.add(String.valueOf(entry));
            }
            transformations.add(entries.toString());
        }
        return "{\"rate\":" + tune.rate() + ",\"timers\":" + timers
                + ",\"sources\":" + sources + ",\"transformations\":" + transformations
                + "}";
    }

    /** The line of a frame that reads {@code row} (7.4), {@code kept} the
     *  values each timer keeps before it and {@code steps} the sync length
     *  of each voice before it, which the frame sets. */
    private static String frame(Tune tune, Row row, Map<Timer, Kept> kept,
                                Map<Voice, Integer> steps) {
        StringJoiner writes = new StringJoiner(",", "{", "}");
        for (Map.Entry<Register, Integer> one : Tunes.registers(row).entrySet()) {
            writes.add("\"" + Chip.number(one.getKey()) + "\":" + one.getValue());
        }
        // the voices the row syncs in voice order, where it syncs one, and
        // the voices whose sync length after the row is other than 1, with
        // the length, where there is one (7.4)
        StringJoiner syncs = new StringJoiner(",", "[", "]");
        StringJoiner lengths = new StringJoiner(",", "{", "}");
        for (Voice voice : Voice.values()) {
            if (row.syncs().contains(voice)) {
                syncs.add('"' + voice.name() + '"');
            }
            int after = Tunes.steps(row, voice, steps.getOrDefault(voice, Tunes.FIRST_STEPS));
            steps.put(voice, after);
            if (after != 1) {
                lengths.add('"' + voice.name() + "\":" + after);
            }
        }
        StringJoiner operations = new StringJoiner(",", "{", "}");
        for (Map.Entry<Timer, Operation> one : Tunes.operations(row).entrySet()) {
            Kept after = kept.getOrDefault(one.getKey(), Kept.NONE).after(one.getValue());
            kept.put(one.getKey(), after);
            operations.add('"' + one.getKey().name() + "\":"
                    + operation(tune, one.getValue(), after));
        }
        return "{\"result\":0,\"w\":" + writes
                + (row.syncs().isEmpty() ? "" : ",\"s\":" + syncs)
                + (lengths.length() == 2 ? "" : ",\"lengths\":" + lengths)
                + (row.claims().isEmpty() ? "" : ",\"claims\":" + letters(Tunes.claims(row)))
                + (row.restores().isEmpty() ? ""
                        : ",\"restores\":" + letters(Tunes.restores(row)))
                + ",\"e\":" + operations + "}";
    }

    /** The timers of a claim or a restore, each its letter, in timer order
     *  (7.4). */
    private static String letters(Set<Timer> timers) {
        StringJoiner out = new StringJoiner(",", "[", "]");
        for (Timer timer : timers) {
            out.add('"' + timer.name() + '"');
        }
        return out.toString();
    }

    /** The object of an operation, as the table of 7.4 lists it, {@code
     *  after} the values its timer keeps after it: a start records every
     *  field, the target, the prescaler, the count and the parts those its
     *  timer keeps, and a change the fields it has and its two resets. */
    private static String operation(Tune tune, Operation effect, Kept after) {
        return switch (effect) {
            case Start start -> "{\"start\":{\"target\":\""
                    + Tunes.name(after.target().orElseThrow())
                    + "\",\"source\":" + start.source()
                    + ",\"prescaler\":" + Chip.divides(after.prescaler().orElseThrow())
                    + ",\"count\":" + after.count().orElseThrow()
                    + ",\"timerReset\":" + start.change().timerReset()
                    + ",\"placeReset\":" + start.change().placeReset()
                    + ",\"deferred\":" + start.deferred()
                    + ",\"mapping\":" + parts(after.parts(after.target().orElseThrow()))
                    + ",\"first\":" + Tunes.cut(tune, start).first()
                    + ",\"last\":" + Tunes.cut(tune, start).last() + "}}";
            case Change change -> {
                StringJoiner fields = new StringJoiner(",", "{\"change\":{", "}}");
                change.prescaler().ifPresent(prescaler ->
                        fields.add("\"prescaler\":" + Chip.divides(prescaler)));
                change.count().ifPresent(count -> fields.add("\"count\":" + count));
                fields.add("\"timerReset\":" + change.timerReset());
                fields.add("\"placeReset\":" + change.placeReset());
                if (!change.mapping().isEmpty()) {
                    fields.add("\"mapping\":" + mapping(change.mapping()));
                }
                change.cut().ifPresent(cut -> {
                    fields.add("\"first\":" + cut.first());
                    fields.add("\"last\":" + cut.last());
                });
                yield fields.toString();
            }
            case Stop ignored -> "{\"stop\":{}}";
        };
    }

    /**
     * The mapping of a start: 0 where the part of every register of its
     * target is the identity, and otherwise an array of those parts in the
     * register order of the target, 0 the identity and n transformation n
     * (7.4).
     */
    private static String parts(List<Integer> parts) {
        if (Tunes.isIdentity(parts)) {
            return "0";
        }
        StringJoiner out = new StringJoiner(",", "[", "]");
        for (int part : parts) {
            out.add(String.valueOf(part));
        }
        return out.toString();
    }

    /** The mapping of a change: an object of the parts it lists, keyed by
     *  register number as text in ascending order, each with its
     *  transformation number (7.4). */
    private static String mapping(Map<Register, Integer> mapping) {
        StringJoiner out = new StringJoiner(",", "{", "}");
        for (Map.Entry<Register, Integer> one : Tunes.ordered(mapping).entrySet()) {
            out.add("\"" + Chip.number(one.getKey()) + "\":" + one.getValue());
        }
        return out.toString();
    }

    /** One pass of the tune: the first line, then a frame a row (4.2). */
    static List<String> record(Tune tune) {
        return record(tune, 1 + Tunes.size(tune.table()));
    }

    /**
     * The first line and {@code lines} minus one frames (7.5): the rows in
     * order, then the rows from the repeat row again for a tune that
     * repeats, and the line of the frame after the end for one that plays
     * once, where the record ends. The values each timer keeps and the
     * sync length of each voice run on through the wrap.
     */
    static List<String> record(Tune tune, int lines) {
        List<Row> rows = new ArrayList<>();
        for (Row row : Tunes.rows(tune)) {
            rows.add(row);
        }
        var repeat = tune.table().repeat();
        List<String> out = new ArrayList<>();
        Map<Timer, Kept> kept = new EnumMap<>(Timer.class);
        Map<Voice, Integer> steps = new EnumMap<>(Voice.class);
        out.add(first(tune));
        for (int at = 0; out.size() < lines; at++) {
            if (at < rows.size()) {
                out.add(frame(tune, rows.get(at), kept, steps));
            } else if (repeat.isEmpty()) {
                out.add("{\"result\":-1}");
                break;
            } else {
                int loop = rows.size() - repeat.getAsInt();
                out.add(frame(tune, rows.get(repeat.getAsInt() + (at - rows.size()) % loop),
                        kept, steps));
            }
        }
        return out;
    }
}
