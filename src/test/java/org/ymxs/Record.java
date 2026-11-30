package org.ymxs;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Mapping;
import org.ymxs.YMXS.Part;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Recut;
import org.ymxs.YMXS.Remap;
import org.ymxs.YMXS.Retune;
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
        for (Source source : Tunes.sources(tune)) {
            // one list, the values of row 0 then those of row 1 and so on,
            // which a source of one value a row reads as a value a row (7.3)
            StringJoiner values = new StringJoiner(",", "[", "]");
            for (List<Integer> row : Tunes.rows(source).rows()) {
                for (int value : row) {
                    values.add(String.valueOf(value));
                }
            }
            var repeat = Tunes.rows(source).repeat();
            sources.add("{\"rows\":" + values + ",\"repeat\":"
                    + (repeat.isPresent() ? String.valueOf(repeat.getAsInt()) : "null")
                    + "}");
        }
        // each transformation the list of its entries in key order (7.3)
        StringJoiner transformations = new StringJoiner(",", "[", "]");
        for (Transformation transformation : Tunes.transformations(tune)) {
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

    /** The line of a frame that reads {@code row} (7.4). */
    static String frame(Tune tune, Row row) {
        StringJoiner writes = new StringJoiner(",", "{", "}");
        for (Map.Entry<Register, Integer> one : Tunes.registers(row).entrySet()) {
            writes.add("\"" + Chip.number(one.getKey()) + "\":" + one.getValue());
        }
        // the voices the row syncs in voice order, where it syncs one, and
        // the voices of a sync length other than 1 with the length, where
        // the row has one (7.4)
        StringJoiner syncs = new StringJoiner(",", "[", "]");
        StringJoiner steps = new StringJoiner(",", "{", "}");
        for (Voice voice : Voice.values()) {
            if (row.syncs().contains(voice)) {
                syncs.add('"' + voice.name() + '"');
            }
            if (Tunes.steps(row, voice) != 1) {
                steps.add('"' + voice.name() + "\":" + Tunes.steps(row, voice));
            }
        }
        StringJoiner operations = new StringJoiner(",", "{", "}");
        for (Map.Entry<Timer, Operation> one : Tunes.operations(row).entrySet()) {
            operations.add('"' + one.getKey().name() + "\":" + operation(tune, one.getValue()));
        }
        return "{\"result\":0,\"w\":" + writes
                + (row.syncs().isEmpty() ? "" : ",\"s\":" + syncs)
                + (steps.length() == 2 ? "" : ",\"lengths\":" + steps)
                + ",\"e\":" + operations + "}";
    }

    /** The object of an operation, as the table of 7.4 lists it. */
    private static String operation(Tune tune, Operation effect) {
        return switch (effect) {
            case Start start -> "{\"start\":{\"target\":\""
                    + Tunes.name(Tunes.target(start.connection()))
                    + "\",\"source\":" + Tunes.number(Tunes.sources(tune), start.connection())
                    + ",\"prescaler\":" + Chip.divides(start.timing().prescaler())
                    + ",\"count\":" + start.timing().count()
                    + ",\"timerReset\":" + start.timing().timerReset()
                    + ",\"placeReset\":" + start.timing().placeReset()
                    + ",\"deferred\":" + start.deferred()
                    + ",\"mapping\":" + mapping(tune, start.mapping())
                    + ",\"first\":" + start.cut().first()
                    + ",\"last\":" + start.cut().last() + "}}";
            case Retune retune -> "{\"retune\":{\"prescaler\":"
                    + Chip.divides(retune.timing().prescaler())
                    + ",\"count\":" + retune.timing().count()
                    + ",\"timerReset\":" + retune.timing().timerReset()
                    + ",\"placeReset\":" + retune.timing().placeReset() + "}}";
            case Stop ignored -> "{\"stop\":{}}";
            case Remap remap -> "{\"remap\":{\"mapping\":"
                    + mapping(tune, remap.mapping()) + "}}";
            case Recut recut -> "{\"recut\":{\"first\":" + recut.cut().first()
                    + ",\"last\":" + recut.cut().last() + "}}";
        };
    }

    /**
     * Encodes the recorder's mapping field: 0 for identity at every
     * value, otherwise part numbers in order. Identity is 0;
     * transformations use their numbers from SPEC.md 1.9 (7.4).
     */
    private static String mapping(Tune tune, Mapping mapping) {
        if (Tunes.isIdentity(mapping)) {
            return "0";
        }
        List<Transformation> transformations = Tunes.transformations(tune);
        StringJoiner parts = new StringJoiner(",", "[", "]");
        for (Part part : mapping.parts()) {
            parts.add(String.valueOf(Tunes.number(transformations, part)));
        }
        return parts.toString();
    }

    /** One pass of the tune: the first line, then a frame a row (4.2). */
    static List<String> record(Tune tune) {
        return record(tune, 1 + Tunes.size(tune.table()));
    }

    /**
     * The first line and {@code lines} minus one frames (7.5): the rows in
     * order, then the rows from the repeat row again for a tune that
     * repeats, and the line of the frame after the end for one that plays
     * once, where the record ends.
     */
    static List<String> record(Tune tune, int lines) {
        List<Row> rows = new ArrayList<>();
        for (Row row : Tunes.rows(tune)) {
            rows.add(row);
        }
        var repeat = tune.table().repeat();
        List<String> out = new ArrayList<>();
        out.add(first(tune));
        for (int at = 0; out.size() < lines; at++) {
            if (at < rows.size()) {
                out.add(frame(tune, rows.get(at)));
            } else if (repeat.isEmpty()) {
                out.add("{\"result\":-1}");
                break;
            } else {
                int loop = rows.size() - repeat.getAsInt();
                out.add(frame(tune, rows.get(repeat.getAsInt() + (at - rows.size()) % loop)));
            }
        }
        return out;
    }
}
