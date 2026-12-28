package org.ymxs;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import org.ymxs.Tunes.Kept;
import org.ymxs.YMXS.Change;
import org.ymxs.YMXS.Detune;
import org.ymxs.YMXS.Operation;
import org.ymxs.YMXS.Register;
import org.ymxs.YMXS.Row;
import org.ymxs.YMXS.Scale;
import org.ymxs.YMXS.Source;
import org.ymxs.YMXS.Start;
import org.ymxs.YMXS.Stop;
import org.ymxs.YMXS.Target;
import org.ymxs.YMXS.Timer;
import org.ymxs.YMXS.Transformation;
import org.ymxs.YMXS.Tune;
import org.ymxs.YMXS.Voice;

/**
 * Makes the record of SPEC.md 7: a header for the tune, and then a line for
 * each frame. It reads the tune and does not need a chip, because a line has
 * the registers that the row sets (7.4).
 *
 * <p>From frame to frame it remembers the values that each timer keeps and
 * the sync length of each voice, also when the tune repeats (SPEC.md 1.6,
 * 1.7).
 *
 * <p>{@link RecordTest} compares it with the example of 7.6, and the records
 * of the conformance kit are written with it.
 */
final class Record {

    private Record() {}

    /** The header (7.3). */
    static String first(Tune tune) {
        StringJoiner timers = new StringJoiner(",", "[", "]");
        for (Timer timer : Tunes.timers(tune)) {
            timers.add('"' + timer.name() + '"');
        }
        StringJoiner sources = new StringJoiner(",", "[", "]");
        for (Source source : tune.sources()) {
            // one list with the values of row 0, then those of row 1, and so
            // on (7.3)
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
        // the scales and the detunes are there only where the tune has them,
        // so the header of every other tune stays as it is (7.3)
        return "{\"rate\":" + tune.rate() + ",\"timers\":" + timers
                + ",\"sources\":" + sources + ",\"transformations\":"
                + entries(tune.transformations().stream().map(Transformation::entries).toList())
                + tune.toneScale().map(scale -> ",\"toneScale\":" + scale(scale)).orElse("")
                + tune.buzzerScale().map(scale -> ",\"buzzerScale\":" + scale(scale)).orElse("")
                + (tune.detunes().isEmpty() ? "" : ",\"detunes\":"
                        + entries(tune.detunes().stream().map(Detune::entries).toList()))
                + "}";
    }

    /** The entries of the transformations or of the detunes, each a list
     *  (7.3). */
    private static String entries(List<List<Integer>> lists) {
        StringJoiner out = new StringJoiner(",", "[", "]");
        for (List<Integer> list : lists) {
            StringJoiner entries = new StringJoiner(",", "[", "]");
            for (int entry : list) {
                entries.add(String.valueOf(entry));
            }
            out.add(entries.toString());
        }
        return out.toString();
    }

    /** A scale (7.3). */
    private static String scale(Scale scale) {
        return "{\"period\":" + scale.period() + ",\"octave\":" + scale.octave() + "}";
    }

    /** The line of a frame (7.4). {@code kept} has the values that each timer
     *  keeps before the row, and {@code steps} the sync length of each voice.
     *  The frame updates both. */
    private static String frame(Tune tune, Row row, Map<Timer, Kept> kept,
                                Map<Voice, Integer> steps) {
        StringJoiner writes = new StringJoiner(",", "{", "}");
        for (Map.Entry<Register, Integer> one : Tunes.registers(row).entrySet()) {
            writes.add("\"" + Chip.number(one.getKey()) + "\":" + one.getValue());
        }
        // the voices that the row syncs, and those with a sync length other
        // than 1 after the row; each is left out where there are none (7.4)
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

    /** The timers of a claim or a restore, each as its letter (7.4). */
    private static String letters(Set<Timer> timers) {
        StringJoiner out = new StringJoiner(",", "[", "]");
        for (Timer timer : timers) {
            out.add('"' + timer.name() + '"');
        }
        return out.toString();
    }

    /** An operation (7.4). {@code after} has the values that its timer keeps
     *  after it. A start has those of its target in the record: the mapping,
     *  and for a pitch target the note and the detune. A change has only the
     *  fields that it sets, with its two resets. */
    private static String operation(Tune tune, Operation effect, Kept after) {
        return switch (effect) {
            case Start start -> {
                Target target = after.target().orElseThrow();
                yield "{\"start\":{\"target\":\"" + Tunes.name(target)
                        + "\",\"source\":" + start.source()
                        + ",\"prescaler\":" + Chip.divides(after.prescaler().orElseThrow())
                        + ",\"count\":" + after.count().orElseThrow()
                        + ",\"timerReset\":" + start.change().timerReset()
                        + ",\"placeReset\":" + start.change().placeReset()
                        + ",\"deferred\":" + start.deferred()
                        + ",\"mapping\":" + parts(parts(target, after))
                        + (Tunes.isPitch(target) ? ",\"note\":" + after.note().orElseThrow()
                                + ",\"detune\":" + after.detune().orElseThrow() : "")
                        + ",\"first\":" + Tunes.cut(tune, start).first()
                        + ",\"last\":" + Tunes.cut(tune, start).last() + "}}";
            }
            case Change change -> {
                StringJoiner fields = new StringJoiner(",", "{\"change\":{", "}}");
                change.prescaler().ifPresent(prescaler ->
                        fields.add("\"prescaler\":" + Chip.divides(prescaler)));
                change.count().ifPresent(count -> fields.add("\"count\":" + count));
                fields.add("\"timerReset\":" + change.timerReset());
                fields.add("\"placeReset\":" + change.placeReset());
                if (!change.mapping().isEmpty() || change.levelPart().isPresent()
                        || change.shapePart().isPresent()) {
                    fields.add("\"mapping\":" + mapping(change));
                }
                change.note().ifPresent(note -> fields.add("\"note\":" + note));
                change.detune().ifPresent(detune -> fields.add("\"detune\":" + detune));
                change.cut().ifPresent(cut -> {
                    fields.add("\"first\":" + cut.first());
                    fields.add("\"last\":" + cut.last());
                });
                yield fields.toString();
            }
            case Stop ignored -> "{\"stop\":{}}";
        };
    }

    /** The parts of a start: those of the registers of its target, or on a
     *  pitch target the level part and on {@code pitchBuzzer} also the shape
     *  part (7.4). */
    private static List<Integer> parts(Target target, Kept kept) {
        if (!Tunes.isPitch(target)) {
            return kept.parts(target);
        }
        return List.of(kept.levelPart().orElse(Tunes.IDENTITY),
                kept.shapePart().orElse(Tunes.IDENTITY)).subList(0, Tunes.columns(target));
    }

    /** The mapping of a start: 0 where every part is the identity, and
     *  otherwise an array with all its parts (7.4). */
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

    /** The mapping of a change: an object with the part of each register that
     *  it lists, by the number of the register, and then the level part and the
     *  shape part (7.4). */
    private static String mapping(Change change) {
        StringJoiner out = new StringJoiner(",", "{", "}");
        for (Map.Entry<Register, Integer> one : Tunes.ordered(change.mapping()).entrySet()) {
            out.add("\"" + Chip.number(one.getKey()) + "\":" + one.getValue());
        }
        change.levelPart().ifPresent(part -> out.add("\"level\":" + part));
        change.shapePart().ifPresent(part -> out.add("\"shape\":" + part));
        return out.toString();
    }

    /** The header and one pass of the tune, a line for each row (4.2). */
    static List<String> record(Tune tune) {
        return record(tune, 1 + Tunes.size(tune.table()));
    }

    /**
     * The first {@code lines} lines of the record (7.5). A tune that repeats
     * goes on from its repeat row. One that plays once has a line for the
     * frame after its end, and the record ends there.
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
