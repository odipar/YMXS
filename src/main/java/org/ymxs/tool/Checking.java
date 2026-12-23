package org.ymxs.tool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.ymxs.Text;
import org.ymxs.Tunes;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Tune;

/**
 * The tool {@code ymxs-check}: checks the tunes on standard input, and copies
 * the same text to standard output, so that it can be part of a pipe
 * (tools.md 5).
 *
 * <p>With an error, in the file or in a tune, a player cannot play the tune.
 * The output is then empty and the exit code 1, so that the rest of the pipe
 * does not go on with it.
 *
 * <p>With a warning a tune breaks a rule of SPEC.md 6. It plays, but may
 * sound different from what its writer meant. Only the writer can judge that,
 * so the text is copied and the exit code is 0. With {@code -unheard} the tool
 * writes the tunes itself, without the periods that rule 5 reports.
 */
public final class Checking {

    private Checking() {
    }

    public static void main(String[] args) {
        Help.of("ymxs-check", args);
        List<String> rest = new ArrayList<>(Arrays.asList(args));
        Tool tool = Tool.of("ymxs-check", rest);
        String text = tool.text();
        Multi multi;
        try {
            multi = tool.heard(Text.read(text));
        } catch (IllegalArgumentException no) {
            throw tool.wrong(Tool.WRONG, String.valueOf(no.getMessage()));
        }
        tool.write(tool.filters() ? Text.write(multi) : text);
        int rows = 0;
        int sources = 0;
        for (Tune tune : multi.tunes()) {
            rows += Tunes.size(tune.table());
            sources += tune.sources().size();
        }
        tool.report(Tool.count(multi.tunes().size(), "tune", "tunes") + ", "
                + Tool.count(rows, "row", "rows") + ", "
                + Tool.count(sources, "source", "sources"));
        int warnings = tool.warnings(multi);
        tool.report(warnings == 0 ? "every rule of SPEC.md 6 is satisfied"
                : Tool.count(warnings, "warning", "warnings"));
    }
}
