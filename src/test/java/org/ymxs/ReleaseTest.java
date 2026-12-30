package org.ymxs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.ymxs.tool.Help;

/**
 * Compares the release in the documents with the version in {@code pom.xml}.
 * The documents have it for {@code go get} and for the tag of the Go module.
 * While the pom has X-SNAPSHOT, for the next release X, the documents have
 * the newest release that is published.
 *
 * <p>RELEASES.md also has the versions of the format that the published
 * release writes and reads. SPEC.md, json.md and csv.md have those of the
 * code here, as {@link Json} defines them.
 */
final class ReleaseTest {

    private static final Path POM = Path.of("pom.xml");

    private static final Path RELEASES = Path.of("doc/RELEASES.md");

    private static String read(Path at) throws IOException {
        return Files.readString(at);
    }

    /** The version in the pom, which is the first one in it. */
    private static String version() throws IOException {
        Matcher said = Pattern.compile("<version>([^<]+)</version>").matcher(read(POM));
        assertTrue(said.find(), "pom.xml names no version");
        return said.group(1);
    }

    /** The end of the version in the pom while it is for the next release. */
    private static final String SNAPSHOT = "-SNAPSHOT";

    /** The newest release in RELEASES.md. */
    private static String newest() throws IOException {
        Matcher listed = Pattern.compile("^### (\\d+\\.\\d+\\.\\d+), ",
                Pattern.MULTILINE).matcher(read(RELEASES));
        assertTrue(listed.find(), "RELEASES.md lists no release");
        return listed.group(1);
    }

    /** The release that the documents must have: the version in the pom, or
     *  the newest release in RELEASES.md while the pom is for the next one.
     */
    private static String released() throws IOException {
        return version().endsWith(SNAPSHOT) ? newest() : version();
    }

    @Test
    void theVersionOfTheToolsIsThatOfTheBuild() throws IOException {
        assertEquals(released(), Help.version(), "go/help/version.txt");
    }

    @Test
    void theNewestReleaseListedIsTheVersionOfTheBuild() throws IOException {
        if (!version().endsWith(SNAPSHOT)) {
            assertEquals(version(), newest(),
                    "the newest release listed is the version the pom names");
            return;
        }
        List<Integer> toward = figures(version().replace(SNAPSHOT, ""));
        List<Integer> listed = figures(newest());
        int at = 0;
        while (at < 2 && toward.get(at).equals(listed.get(at))) {
            at++;
        }
        assertTrue(toward.get(at) > listed.get(at), "the pom builds " + version()
                + ", which is no release after the newest listed, " + newest());
    }

    /** The numbers of a list such as {@code 7, 6, 5, 4 and 3}, in order. */
    private static List<Integer> figures(String list) {
        List<Integer> out = new ArrayList<>();
        Matcher figure = Pattern.compile("\\d+").matcher(list);
        while (figure.find()) {
            out.add(Integer.parseInt(figure.group()));
        }
        return out;
    }

    /** The versions that the tools of a release write, as a document lists
     *  them. A multi without pitches is version 15, also from version 16 on,
     *  and one without a level part and a shape part is version 16 at most
     *  (json.md 2.1). */
    private static String written(int version) {
        return version < Json.PITCHES ? Integer.toString(version)
                : version < Json.PITCH_PARTS ? Json.ONE_COLUMN + " or " + version
                : Json.ONE_COLUMN + ", " + Json.PITCHES + " or " + version;
    }

    @Test
    void theVersionsOfTheStructureListedAreThoseOfTheNewestRelease() throws IOException {
        String releases = read(RELEASES);
        var row = Figures.row(releases, "Published", "YMXS");
        int version = Math.toIntExact(Figures.value(releases, "Release", newest(), 0));
        assertTrue(version >= Json.OLDEST && version <= Json.VERSION);
        assertEquals(List.of("`v" + released() + "`", "`go/v" + released() + "`",
                written(version), Json.OLDEST + " to " + version), row);
        assertTrue(read(Path.of("doc/tools.md")).contains("(RELEASES.md)"));
    }

    @Test
    void theVersionsTheSpecificationsListAreTheVersionsOfTheJavaTree() throws IOException {
        String spec = read(Path.of("doc/SPEC.md"));
        assertEquals(List.of(written(Json.VERSION), Json.OLDEST + " to " + Json.VERSION),
                Figures.row(spec, "Structure", "YMXS"));
        assertTrue(read(Path.of("doc/json.md")).contains("(SPEC.md#the-ymxs-format)"));
        String csv = read(Path.of("doc/csv.md"));
        assertTrue(Figures.row(csv, "Column", "`version`").getFirst().contains("(SPEC.md#the-ymxs-format)"));
    }

    @Test
    void theModuleAReaderFetchesIsTheVersionOfTheBuild() throws IOException {
        Matcher said = Pattern.compile("go get github\\.com/odipar/ymxs/go@v(\\S+)")
                .matcher(read(Path.of("README.md")));
        assertTrue(said.find(), "README.md fetches no module");
        assertEquals(released(), said.group(1),
                "README.md fetches another version than the pom names");
    }
}
