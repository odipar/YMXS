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

/**
 * The release the documents name against the release the build is.
 *
 * <p>{@code pom.xml} has the version, {@code release/publish.sh} reads
 * it out of there, and three documents list it: what a reader runs
 * {@code go get} with, and the tag a version of the Go module has. They
 * were once a release apart: README.md fetched 0.3.3 of a module the pom
 * had at 0.3.4. A pom of X-SNAPSHOT builds a branch toward release X, and
 * the documents list the newest release published, below X.
 *
 * <p>RELEASES.md also lists the version of the structure a writer writes
 * and the versions a reader reads, those of the newest release published,
 * which the release commit updates. SPEC.md, json.md and csv.md list the
 * version a writer of this tree writes and the versions it reads, which
 * the Java tree defines in {@link Json}.
 */
final class ReleaseTest {

    private static final Path POM = Path.of("pom.xml");

    private static final Path RELEASES = Path.of("doc/RELEASES.md");

    private static String read(Path at) throws IOException {
        return Files.readString(at);
    }

    /** The version of this repository, the first one the pom names. */
    private static String version() throws IOException {
        Matcher said = Pattern.compile("<version>([^<]+)</version>").matcher(read(POM));
        assertTrue(said.find(), "pom.xml names no version");
        return said.group(1);
    }

    /** The suffix of a pom's version that builds toward a release. */
    private static final String SNAPSHOT = "-SNAPSHOT";

    /** The newest release RELEASES.md lists. */
    private static String newest() throws IOException {
        Matcher listed = Pattern.compile("^### (\\d+\\.\\d+\\.\\d+), ",
                Pattern.MULTILINE).matcher(read(RELEASES));
        assertTrue(listed.find(), "RELEASES.md lists no release");
        return listed.group(1);
    }

    /** The release the documents list: the pom's version, and the newest
     *  release listed where the pom builds toward the next one. */
    private static String released() throws IOException {
        return version().endsWith(SNAPSHOT) ? newest() : version();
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

    /** The figures of a list such as {@code 7, 6, 5, 4 and 3}, in order. */
    private static List<Integer> figures(String list) {
        List<Integer> out = new ArrayList<>();
        Matcher figure = Pattern.compile("\\d+").matcher(list);
        while (figure.find()) {
            out.add(Integer.parseInt(figure.group()));
        }
        return out;
    }

    @Test
    void theVersionsOfTheStructureListedAreThoseOfTheNewestRelease() throws IOException {
        String releases = read(RELEASES);
        var row = Figures.row(releases, "Published", "YMXS");
        int version = Math.toIntExact(Figures.value(releases, "Release", newest(), 0));
        assertTrue(version >= Json.OLDEST && version <= Json.VERSION);
        assertEquals(List.of("`v" + released() + "`", "`go/v" + released() + "`",
                Integer.toString(version), Json.OLDEST + " to " + version), row);
        assertTrue(read(Path.of("doc/tools.md")).contains("(RELEASES.md)"));
    }

    @Test
    void theVersionsTheSpecificationsListAreTheVersionsOfTheJavaTree() throws IOException {
        String spec = read(Path.of("doc/SPEC.md"));
        assertEquals(List.of(Integer.toString(Json.VERSION), Json.OLDEST + " to " + Json.VERSION),
                Figures.row(spec, "Structure", "YMXS"));
        assertTrue(read(Path.of("doc/json.md")).contains("(SPEC.md#the-ymxs-format)"));
        String csv = read(Path.of("doc/csv.md"));
        assertTrue(Figures.row(csv, "column", "`version`").getFirst().contains("(SPEC.md#the-ymxs-format)"));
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
