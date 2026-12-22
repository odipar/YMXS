package org.ymxs.tool;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * The help of each tool, for {@code -help}, {@code -h} and {@code --help}. It
 * is in the file {@code go/help/<tool>.txt}, which the build copies for this
 * class. The Java and Go tools therefore write the same text (doc/tools.md
 * 3.8).
 */
public final class Help {

    /** The three names of the flag. */
    public static final List<String> FLAGS = List.of("-help", "-h", "--help");

    private Help() {
    }

    /** The help of a tool. */
    public static byte[] text(String tool) {
        try (InputStream in = Help.class.getResourceAsStream("help/" + tool + ".txt")) {
            if (in == null) {
                throw new IllegalStateException("no help for " + tool);
            }
            return in.readAllBytes();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /**
     * Writes the help and exits with 0 where {@code args} has one of these
     * flags, and otherwise returns. This comes before any other argument or
     * the input is read. The exit code is 2 where the write fails
     * (doc/tools.md 3.5).
     */
    public static void of(String tool, String[] args) {
        if (List.of(args).stream().noneMatch(FLAGS::contains)) {
            return;
        }
        byte[] text = text(tool);
        PrintStream out = System.out;
        out.write(text, 0, text.length);
        out.flush();
        if (out.checkError()) {
            System.err.println(tool + ": cannot write standard output");
            System.exit(Tool.FAILED);
        }
        System.exit(Tool.DONE);
    }
}
