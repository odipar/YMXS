package org.ymxs.tool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.ymxs.Text;
import org.ymxs.YMXS.Multi;
import org.ymxs.YMXS.Tune;

/**
 * The tool {@code ymxs-merge}: reads several files on standard input, one
 * after another, and writes one with all their tunes, in the same order
 * (tools.md 6).
 *
 * <pre>
 *   cat one.json two.json | ymxs-merge &gt; both.json
 * </pre>
 */
public final class Merge {

    private Merge() {
    }

    public static void main(String[] args) {
        Help.of("ymxs-merge", args);
        List<String> rest = new ArrayList<>(Arrays.asList(args));
        Tool tool = Tool.of("ymxs-merge", rest);
        List<Multi> read;
        try {
            read = Text.readAll(tool.text());
        } catch (IllegalArgumentException no) {
            throw tool.wrong(Tool.WRONG, String.valueOf(no.getMessage()));
        }
        List<Tune> tunes = new ArrayList<>();
        for (Multi one : read) {
            tunes.addAll(one.tunes());
        }
        if (tunes.isEmpty()) {
            throw tool.wrong(Tool.WRONG, "no tune to merge: a multi is one tune at least");
        }
        Multi multi = tool.heard(new Multi(tunes));
        tool.warnings(multi);
        tool.write(Text.write(multi));
        tool.report(Tool.count(read.size(), "file", "files") + " with "
                + Tool.count(tunes.size(), "tune", "tunes"));
    }
}
