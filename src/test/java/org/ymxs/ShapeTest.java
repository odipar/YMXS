package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.ymxs.doc.Documents;
import org.junit.jupiter.api.Test;

/**
 * Checks every document: the width of its lines, its links, and the clauses
 * of other documents that it refers to.
 *
 * <p>What a document says about the code is tested elsewhere.
 */
final class ShapeTest {

    /** The widest line of a document. AGENTS.md requires one width. */
    private static final int WIDTH = 78;

    private static List<Path> documents() throws IOException {
        try (Stream<Path> tree = Files.walk(Path.of("."))) {
            return tree.filter(Files::isRegularFile)
                    .filter(at -> at.toString().endsWith(".md"))
                    .filter(at -> !at.toString().contains("/target/"))
                    .filter(at -> !at.toString().contains("/.git"))
                    .sorted()
                    .toList();
        }
    }

    @Test
    void everyDocumentKeepsOneWrapWidth() throws IOException {
        List<Path> documents = documents();
        assertTrue(documents.size() > 2, () -> "only " + documents.size()
                + " documents read; the check is asleep");
        List<String> wide = Documents.wide(documents, WIDTH);
        assertTrue(wide.isEmpty(), () -> String.join("\n", wide)
                + "\nAGENTS.md sets one wrap width, and a document keeps it.");
    }

    /** The numbers of the clauses in a document: those of its headings, and
     *  the bold ones that begin a clause. */
    private static Set<String> clauses(Path at) throws IOException {
        Set<String> out = new TreeSet<>();
        String said = Files.readString(at);
        Matcher heading = Pattern.compile("^#{1,4} (\\d+(?:\\.\\d+)*)\\.?\\s",
                Pattern.MULTILINE).matcher(said);
        while (heading.find()) {
            out.add(heading.group(1));
        }
        Matcher bold = Pattern.compile("^\\*\\*(\\d+(?:\\.\\d+)*)\\b",
                Pattern.MULTILINE).matcher(said);
        while (bold.find()) {
            out.add(bold.group(1));
        }
        return out;
    }

    /**
     * A clause that a document refers to in another one must exist there.
     * Documents of other repositories are not checked, and neither is
     * RELEASES.md, which keeps the numbers of its time.
     */
    @Test
    void everyClauseCitedInAnotherDocumentIsDefined() throws IOException {
        Map<Path, Set<String>> defined = new java.util.LinkedHashMap<>();
        List<String> dangling = new ArrayList<>();
        int read = 0;
        for (Path at : documents()) {
            if (at.getFileName().toString().equals("RELEASES.md")) {
                continue;
            }
            String said = Files.readString(at);
            Matcher cited = Pattern.compile("([A-Za-z_]+)\\.md\\)?\\s+(\\d+(?:\\.\\d+)*)")
                    .matcher(said);
            while (cited.find()) {
                Path in = Path.of("doc", cited.group(1) + ".md");
                if (!Files.exists(in)) {
                    in = Path.of(cited.group(1) + ".md");
                }
                if (!Files.exists(in)) {
                    continue;
                }
                if (!defined.containsKey(in)) {
                    defined.put(in, clauses(in));
                }
                read++;
                if (!defined.get(in).contains(cited.group(2))) {
                    dangling.add(at + " cites " + cited.group());
                }
            }
        }
        final int opened = read;
        assertTrue(opened > 40, () -> "only " + opened
                + " citations read; the check is asleep");
        assertTrue(dangling.isEmpty(), () -> String.join("\n", dangling));
    }

    @Test
    void everyLinkLeadsSomewhere() throws IOException {
        List<String> broken = Documents.links(documents());
        assertTrue(broken.isEmpty(), () -> String.join("\n", broken));
    }
}
