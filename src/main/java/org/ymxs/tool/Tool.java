package org.ymxs.tool;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.ymxs.Check;
import org.ymxs.Text;
import org.ymxs.YMXS.Multi;

/**
 * What every tool here shares: it reads one input on standard input,
 * writes one output on standard output, and reports progress and faults on
 * standard error. A tool therefore composes in a pipe, and a redirected
 * run contains the output alone.
 *
 * <p>The exit codes:
 *
 * <table><caption>exits</caption>
 * <tr><td>0</td><td>the tool completed</td></tr>
 * <tr><td>1</td><td>the input is wrong, and the fault is reported</td></tr>
 * <tr><td>2</td><td>the call is wrong, or reading or writing failed</td></tr>
 * </table>
 *
 * <p>{@code -silent} reduces the report to faults.
 */
public final class Tool {

    /** The tool completed. */
    public static final int DONE = 0;

    /** The input is wrong. */
    public static final int WRONG = 1;

    /** The call is wrong, or reading or writing failed. */
    public static final int FAILED = 2;

    /** The flag that reduces the report to faults. */
    public static final String SILENT = "-silent";

    private final String named;
    private boolean reports = true;

    private Tool(String named) {
        this.named = named;
    }

    /** A tool of this name. The flags every tool reads are removed from
     *  {@code args}; the rest remain. */
    public static Tool of(String named, List<String> args, String... flags) {
        Tool tool = new Tool(named);
        List<String> rest = new ArrayList<>();
        for (String arg : args) {
            if (arg.equals(SILENT)) {
                tool.reports = false;
            } else {
                rest.add(arg);
            }
        }
        args.clear();
        args.addAll(rest);
        if (flags.length == 0 && !args.isEmpty()) {
            tool.wrong(FAILED, named + " reads its input on standard input and writes it on"
                    + " standard output. Its flags are " + SILENT + " and -help.");
        }
        return tool;
    }

    /** Everything on standard input, as text. Input outside UTF-8 is an
     *  error (doc/tools.md 1.7). */
    public String text() {
        try {
            return Text.decoded(bytes());
        } catch (IllegalArgumentException no) {
            throw wrong(WRONG, String.valueOf(no.getMessage()));
        }
    }

    /** Everything on standard input, as bytes. */
    public byte[] bytes() {
        try {
            return System.in.readAllBytes();
        } catch (IOException failed) {
            throw wrong(FAILED, "cannot read standard input: " + failed.getMessage());
        }
    }

    /** {@code said} on standard output, the tool's one product. */
    public void write(String said) {
        PrintStream out = System.out;
        byte[] text = said.getBytes(StandardCharsets.UTF_8);
        out.write(text, 0, text.length);
        out.flush();
        if (out.checkError()) {
            throw wrong(FAILED, "cannot write standard output");
        }
    }

    /** {@code said} and a line feed on standard error (doc/tools.md 1.3).
     *  The bytes are UTF-8 in every locale (1.7): a print of the text would
     *  write a {@code ?} for each character outside the locale. */
    private static void line(String said) {
        byte[] text = (said + "\n").getBytes(StandardCharsets.UTF_8);
        System.err.write(text, 0, text.length);
        System.err.flush();
    }

    /** A count and its noun, {@code one} for a count of 1 and {@code many}
     *  for any other: {@code 1 row}, {@code 0 rows}, {@code 2 rows}. */
    public static String count(int count, String one, String many) {
        return count + " " + (count == 1 ? one : many);
    }

    /** Progress, on standard error, unless {@code -silent} was passed. */
    public void report(String said) {
        if (reports) {
            line(named + ": " + said);
        }
    }

    /** Whether the tool reports progress. */
    public boolean reports() {
        return reports;
    }

    /**
     * The warnings of SPEC.md 6 for every tune of {@code multi}, one line
     * each on standard error, and how many there were.
     *
     * <p>Every tool that reads a tune reports these, so a fault a writer
     * left in is named where the tune is used rather than only where it
     * is checked. A warning is a tune that plays, but not as written, so
     * it is reported whether or not {@code -silent} was passed: that flag
     * quiets what a tool reports of its work, and this reports what the tune
     * gets wrong.
     */
    public int warnings(Multi multi) {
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
     * A fault, on standard error, and an exit of {@code with}. This never
     * returns; it is declared as though it did, so that a caller can throw
     * it and a compiler can see the path ends.
     */
    public RuntimeException wrong(int with, String said) {
        line(named + ": " + said);
        System.exit(with);
        throw new UncheckedIOException(new IOException(said));
    }

    /** The calling convention, on standard error, and an exit of 2. */
    public RuntimeException usage(String said) {
        return wrong(FAILED, said);
    }
}
