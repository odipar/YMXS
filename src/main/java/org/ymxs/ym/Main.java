package org.ymxs.ym;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import org.ymxs.Text;
import org.ymxs.Tunes;
import org.ymxs.YMXS.Tune;
import org.ymxs.tool.Help;
import org.ymxs.tool.Tool;

/**
 * The tool {@code ym-to-ymxs}: reads a YM dump on standard input, packed or
 * not, and writes it as JSON on standard output (tools.md 9).
 *
 * <p>With {@code -rROW} the tune repeats to that row, and with {@code -r} it
 * plays once. Otherwise it repeats to the loop frame of the dump, or to row 0
 * where that is past the last row.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        Help.of("ym-to-ymxs", args);
        List<String> rest = new ArrayList<>(Arrays.asList(args));
        Tool tool = Tool.of("ym-to-ymxs", rest, "-r");
        // -r or -rROW, and only one of them (tools.md 9.2).
        OptionalInt repeat = OptionalInt.empty();
        String chosen = "";
        for (String arg : rest) {
            if (arg.startsWith("-r") && !arg.equals("-r")) {
                int row;
                try {
                    // only the digits 0 to 9: parseInt also reads those of
                    // other scripts
                    if (!arg.substring(2).matches("[+-]?[0-9]+")) {
                        throw new NumberFormatException(arg);
                    }
                    row = Integer.parseInt(arg.substring(2));
                } catch (NumberFormatException wrong) {
                    throw tool.usage(arg + " is not a row number");
                }
                // the first row is 0 (SPEC.md 1.4)
                if (row < 0) {
                    throw tool.usage(arg + " is not a row number");
                }
                repeat = OptionalInt.of(row);
            } else if (!arg.equals("-r")) {
                throw tool.usage("ym-to-ymxs reads a dump on standard input and writes"
                        + " JSON on standard output. Its flags are -rROW, -r, -silent,"
                        + " -help and -version, and \"" + arg + "\" is none of them.");
            }
            if (!chosen.isEmpty()) {
                throw tool.usage(chosen + " and " + arg
                        + " are two repeat options, and one is the most");
            }
            chosen = arg;
        }
        boolean looped = chosen.isEmpty();
        Dump.Song song;
        try {
            song = Dump.read(tool.bytes());
        } catch (Dump.Unreadable | IllegalArgumentException no) {
            throw tool.wrong(Tool.WRONG, String.valueOf(no.getMessage()));
        }
        Read.Reading reading;
        try {
            reading = Read.of(song, "ym-to-ymxs",
                    looped ? OptionalInt.of(Read.row(song)) : repeat);
        } catch (IllegalArgumentException outside) {
            throw tool.usage(String.valueOf(outside.getMessage()));
        }
        tool.write(Text.write(Tunes.multi(reading.tune())));
        said(tool, song, reading, looped);
    }

    /** Writes the progress line on standard error. {@code looped} is whether
     *  the tune repeats to the loop frame of the dump. */
    private static void said(Tool tool, Dump.Song song, Read.Reading reading,
                             boolean looped) {
        if (!tool.reports()) {
            return;
        }
        Tune tune = reading.tune();
        StringBuilder out = new StringBuilder(song.format() + " \"" + song.name() + "\" by \""
                + song.author() + "\", " + Tool.count(Tunes.size(tune.table()), "row", "rows")
                + " at " + tune.rate() + " Hz, "
                + Tool.count(tune.sources().size(), "source", "sources") + ", timers "
                + Tunes.timers(tune));
        Read.Said said = reading.said();
        if (said.dropped() > 0) {
            out.append(", ").append(Tool.count(said.dropped(), "slot", "slots"))
                    .append(" this does not read");
        }
        if (said.preempted() > 0) {
            out.append(", ").append(Tool.count(said.preempted(), "frame", "frames"))
                    .append(" a recording kept a square wave off its voice");
        }
        if (said.cutAtRepeat() > 0) {
            out.append(", ").append(Tool.count(said.cutAtRepeat(), "recording", "recordings"))
                    .append(" cut at the row the tune repeats to");
        }
        if (looped && Read.row(song) != song.loopFrame()) {
            out.append(", loop frame ").append(song.loopFrame())
                    .append(" is past the last row and the tune repeats to row ")
                    .append(Read.row(song));
        }
        if (song.clock() != Dump.Song.CLOCK) {
            out.append(", a clock of ").append(song.clock())
                    .append(" Hz: the pitch is not that of the dump");
        }
        tool.report(out.toString());
    }
}
