package org.ymxs.tool;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.ymxs.Check;
import org.ymxs.Text;
import org.ymxs.Unheard;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Tune;

/**
 * The part that all tools share. A tool reads standard input, writes its
 * result to standard output, and reports progress, warnings and errors on
 * standard error. So tools can be connected in a pipe, and a file that the
 * output is redirected to has only the result.
 *
 * <p>With {@code -silent} a tool reports only warnings and errors.
 *
 * <table><caption>The exit codes</caption>
 * <tr><td>0</td><td>the tool completed</td></tr>
 * <tr><td>1</td><td>the input has an error</td></tr>
 * <tr><td>2</td><td>the call is wrong, or a read or a write failed</td></tr>
 * </table>
 */
public final class Tool {

    /** The exit code of a tool that completed. */
    public static final int DONE = 0;

    /** The exit code for an error in the input. */
    public static final int WRONG = 1;

    /** The exit code for a wrong call, or a read or a write that failed. */
    public static final int FAILED = 2;

    /** The flag to report only warnings and errors. */
    public static final String SILENT = "-silent";

    /** The flag to leave out the periods of silent tones and noise. It is for
     *  the tools that read a structure (doc/tools.md 3.9). */
    public static final String UNHEARD = "-unheard";

    private final String named;
    private boolean reports = true;
    private boolean filters;
    private int left;

    private Tool(String named) {
        this.named = named;
    }

    /** A tool with this name. The flags that every tool has are removed from
     *  {@code args}. {@code flags} are those that only this tool has. A tool
     *  without them reads a structure and has {@code -unheard}. Another tool
     *  has it where it is one of {@code flags}. */
    public static Tool of(String named, List<String> args, String... flags) {
        Tool tool = new Tool(named);
        boolean filters = flags.length == 0 || List.of(flags).contains(UNHEARD);
        List<String> rest = new ArrayList<>();
        for (String arg : args) {
            if (arg.equals(SILENT)) {
                tool.reports = false;
            } else if (arg.equals(UNHEARD) && filters) {
                tool.filters = true;
            } else {
                rest.add(arg);
            }
        }
        args.clear();
        args.addAll(rest);
        if (flags.length == 0 && !args.isEmpty()) {
            tool.wrong(FAILED, named + " reads its input on standard input and writes it on"
                    + " standard output. Its flags are " + UNHEARD + ", " + SILENT
                    + ", -help and -version.");
        }
        return tool;
    }

    /** Standard input as text. Input that is not UTF-8 is an error
     *  (doc/tools.md 1.7). */
    public String text() {
        try {
            return Text.decoded(bytes());
        } catch (IllegalArgumentException no) {
            throw wrong(WRONG, String.valueOf(no.getMessage()));
        }
    }

    /** Standard input as bytes. */
    public byte[] bytes() {
        try {
            return System.in.readAllBytes();
        } catch (IOException failed) {
            throw wrong(FAILED, "cannot read standard input: " + failed.getMessage());
        }
    }

    /** Writes the result to standard output. */
    public void write(String said) {
        PrintStream out = System.out;
        byte[] text = said.getBytes(StandardCharsets.UTF_8);
        out.write(text, 0, text.length);
        out.flush();
        if (out.checkError()) {
            throw wrong(FAILED, "cannot write standard output");
        }
    }

    /** Writes a line to standard error, always in UTF-8 (doc/tools.md 1.3,
     *  1.7). A print would use the locale, and write a {@code ?} for each
     *  character that it does not have. */
    private static void line(String said) {
        byte[] text = (said + "\n").getBytes(StandardCharsets.UTF_8);
        System.err.write(text, 0, text.length);
        System.err.flush();
    }

    /** A number with its noun, singular or plural: {@code 1 row},
     *  {@code 2 rows}. */
    public static String count(int count, String one, String many) {
        return count + " " + (count == 1 ? one : many);
    }

    /** Reports progress on standard error, unless {@code -silent} is set. */
    public void report(String said) {
        if (reports) {
            line(named + ": " + said);
        }
    }

    /** Whether progress is reported. */
    public boolean reports() {
        return reports;
    }

    /** Whether {@code -unheard} is set. */
    public boolean filters() {
        return filters;
    }

    /** The multi for the output. With {@code -unheard} its tunes leave out
     *  the periods of silent tones and noise. */
    public Multi heard(Multi multi) {
        if (!filters) {
            return multi;
        }
        List<Tune> tunes = new ArrayList<>();
        for (Tune tune : multi.tunes()) {
            Unheard.Filtered one = Unheard.of(tune);
            tunes.add(one.tune());
            left += one.left();
        }
        return new Multi(tunes);
    }

    /**
     * Reports the warnings of SPEC.md 6 for every tune, one on each line, and
     * returns how many there are. With {@code -unheard} the number of values
     * that {@link #heard} left out comes before them, as a progress line.
     *
     * <p>Every tool that reads a tune does this, so that a writer sees them
     * without a separate check. They are reported with {@code -silent} too,
     * since they are about the tune and not about the progress of the tool.
     */
    public int warnings(Multi multi) {
        if (filters) {
            report(count(left, "period value", "period values")
                    + " of silent voices left out");
        }
        int count = 0;
        for (int at = 0; at < multi.tunes().size(); at++) {
            for (String one : Check.writing(multi.tunes().get(at))) {
                line(named + ": warning: "
                        + (multi.tunes().size() == 1 ? "" : "tune " + (at + 1) + ": ")
                        + one);
                count++;
            }
        }
        return count;
    }

    /**
     * Reports an error and exits. This never returns. It has a return type so
     * that a caller can write {@code throw tool.wrong(...)}, which tells the
     * compiler that the code ends there.
     */
    public RuntimeException wrong(int with, String said) {
        line(named + ": " + said);
        System.exit(with);
        throw new UncheckedIOException(new IOException(said));
    }

    /** Reports a wrong call, and exits with 2. */
    public RuntimeException usage(String said) {
        return wrong(FAILED, said);
    }
}
