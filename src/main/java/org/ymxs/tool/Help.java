package org.ymxs.tool;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * The text each tool writes for {@code -help}, {@code -h} or
 * {@code --help}: one file a tool, {@code go/help/<tool>.txt}, which the
 * build copies onto the class path and the Go tree embeds, so both trees
 * write the same bytes (doc/tools.md 3.8).
 */
public final class Help {

    /** The three names of the flag. */
    public static final List<String> FLAGS = List.of("-help", "-h", "--help");

    private Help() {
    }

    /** The help of the tool named, as the file has it. */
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
     * The help of the tool named on standard output and an exit of 0 where
     * {@code args} has one of the three names, before any other argument or
     * standard input is read; otherwise a return. A write that fails is an
     * exit of 2, as for the output of a tool (doc/tools.md 3.5).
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
