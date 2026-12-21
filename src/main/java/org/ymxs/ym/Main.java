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
 * {@code ym-to-ymxs}: a YM3!/YM3b/YM5!/YM6! register dump on standard input,
 * JSON on standard output. A distributed {@code .ym} is usually an archive
 * containing the dump, and both forms read.
 *
 * <p>One dump is one tune, so the output is a multi of one.
 * {@code ymxs-merge} combines several.
 *
 * <p>{@code -r} produces a tune that plays once, and {@code -rROW} one
 * that repeats to that row; without either, a tune repeats to the frame
 * the dump marks.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        Help.of("ym-to-ymxs", args);
        List<String> rest = new ArrayList<>(Arrays.asList(args));
        Tool tool = Tool.of("ym-to-ymxs", rest, "-r");
        OptionalInt repeat = OptionalInt.empty();
        boolean chosen = false;
        for (String arg : rest) {
            if (arg.equals("-r")) {
                chosen = true;
            } else if (arg.startsWith("-r")) {
                chosen = true;
                int row;
                try {
                    row = Integer.parseInt(arg.substring(2));
                } catch (NumberFormatException wrong) {
                    throw tool.usage(arg + " is not a row number");
                }
                // rows are numbered from 0 (SPEC.md 1.4)
                if (row < 0) {
                    throw tool.usage(arg + " is not a row number");
                }
                repeat = OptionalInt.of(row);
            } else {
                throw tool.usage("ym-to-ymxs reads a dump on standard input and writes"
                        + " JSON on standard output. Its flags are -rROW, -r, -silent"
                        + " and -help, and \"" + arg + "\" is none of them.");
            }
        }
        Dump.Song song;
        Read.Reading reading;
        try {
            song = Dump.read(tool.bytes());
            reading = Read.of(song, "ym-to-ymxs", chosen ? repeat : OptionalInt.of(row(song)));
        } catch (Dump.Unreadable | IllegalArgumentException no) {
            throw tool.wrong(Tool.WRONG, String.valueOf(no.getMessage()));
        }
        tool.write(Text.write(Tunes.multi(reading.tune())));
        said(tool, song, reading);
    }

    /** The row a dump repeats to, or 0 where it marks none this reads. */
    private static int row(Dump.Song song) {
        long loop = song.loopFrame();
        return loop >= 0 && loop < song.frames() ? (int) loop : 0;
    }

    /** What the dump came to, on standard error. */
    private static void said(Tool tool, Dump.Song song, Read.Reading reading) {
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
        tool.report(out.toString());
    }
}
