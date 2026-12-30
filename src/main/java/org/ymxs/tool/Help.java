package org.ymxs.tool;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * The help of each tool, for {@code -help}, {@code -h} and {@code --help}, and
 * the release, for {@code -version} and {@code --version}. The help is in the
 * file {@code go/help/<tool>.txt} and the release in {@code
 * go/help/version.txt}. The build copies them for this class. The Java and Go
 * tools therefore write the same text (doc/tools.md 3.8).
 */
public final class Help {

    /** The three names of the flag for the help. */
    public static final List<String> FLAGS = List.of("-help", "-h", "--help");

    /** The two names of the flag for the release. */
    private static final List<String> VERSIONS = List.of("-version", "--version");

    /** The word in the link of a text that {@link #text} replaces with the
     *  release. */
    private static final String RELEASE = "VERSION";

    private Help() {
    }

    /** The release of the tools, such as 0.19.6. */
    public static String version() {
        return read("version").strip();
    }

    /** The help of a tool. Its link is to the documents of the release. */
    public static byte[] text(String tool) {
        return read(tool).replace(RELEASE, version()).getBytes(StandardCharsets.UTF_8);
    }

    /** A file of {@code go/help}. */
    private static String read(String tool) {
        try (InputStream in = Help.class.getResourceAsStream("help/" + tool + ".txt")) {
            if (in == null) {
                throw new IllegalStateException("no help for " + tool);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /**
     * Writes the help or the release and exits with 0 where {@code args} has
     * one of these flags, and otherwise returns. With both it writes the
     * help. This comes before any other argument or the input is read. The
     * exit code is 2 where the write fails (doc/tools.md 3.5).
     */
    public static void of(String tool, String[] args) {
        List<String> given = List.of(args);
        boolean help = given.stream().anyMatch(FLAGS::contains);
        if (!help && given.stream().noneMatch(VERSIONS::contains)) {
            return;
        }
        byte[] text = help ? text(tool)
                : (tool + " " + version() + "\n").getBytes(StandardCharsets.UTF_8);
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
