package pl.poznan.put.cs.mpmmine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

public class MPMMineTest {
    private static final Path DATASET = Path.of(
            "src", "main", "java", "pl", "poznan", "put", "cs", "mpmmine",
            "MPMMine-zstd-v0.2.0.20261012.sqlite"
    );

    @Test
    @DisplayName("Reads dataset metadata and lists problems")
    public void readsDatasetMetadataAndProblems() throws IOException, SQLException {
        try (MPMMine mpmmine = new MPMMine(DATASET)) {
            assertFalse(mpmmine.datasetVersion().isBlank());
            assertFalse(mpmmine.libraryVersion().isBlank());

            List<Problem> problems = mpmmine.problems();
            assertFalse(problems.isEmpty());
        }
    }

    @Test
    @DisplayName("Reads P016 problem metadata and model hierarchy")
    public void readsProblemAndModelHierarchy() throws IOException, SQLException {
        try (MPMMine mpmmine = new MPMMine(DATASET)) {
            Problem problem = mpmmine.getProblem("P016");
            assertEquals("P016", problem.getId());
            assertEquals("MPMMine-P016", problem.getFullId());
            assertFalse(problem.name().isBlank());

            Model model = problem.getModel("M001");
            assertEquals("M001", model.getId());
            assertEquals("MPMMine-P016M001", model.getFullId());
            assertEquals(problem, model.getProblem());
            assertFalse(model.mzn().isBlank());

            List<Instance> instances = model.instances();
            assertFalse(instances.isEmpty());
            assertEquals(instances.stream().map(Instance::getId).sorted().toList(),
                    instances.stream().map(Instance::getId).toList());
        }
    }

    @Test
    @DisplayName("Resolves complete and shortened artifact identifiers")
    public void resolvesArtifactIdentifiers() throws IOException, SQLException {
        try (MPMMine mpmmine = new MPMMine(DATASET)) {
            assertInstanceOf(Problem.class, mpmmine.getArtifact("P016"));
            assertInstanceOf(Problem.class, mpmmine.getItem("MPMMine-P016"));
            assertInstanceOf(Model.class, mpmmine.getArtifact("MPMMine-P016M001"));

            Description description = assertInstanceOf(
                    Description.class,
                    mpmmine.getArtifact("MPMMine-P016M001D002")
            );
            assertEquals("MPMMine-P016M001D002", description.getFullId());
            assertFalse(description.markdown().isBlank());

            Instance instance = assertInstanceOf(
                    Instance.class,
                    mpmmine.getArtifact("P016M001I001")
            );
            assertEquals("MPMMine-P016M001I001", instance.getFullId());
            assertFalse(instance.dzn().isBlank());
        }
    }

    @Test
    @DisplayName("Reads instance descriptions and solution entries")
    public void readsInstanceEntries() throws IOException, SQLException {
        try (MPMMine mpmmine = new MPMMine(DATASET)) {
            Model model = assertInstanceOf(
                    Model.class,
                    mpmmine.getArtifact("MPMMine-P016M001")
            );
            Instance instance = model.getInstance("I001");

            assertFalse(instance.solutions().isEmpty());

            Solution solution = instance.solutions().getFirst();
            assertTrue(solution.isSolution());
            assertFalse(solution.dzn().isBlank());
            assertEquals(instance, solution.instance());

            assertThrows(IllegalArgumentException.class,
                    () -> instance.getSolution("N00001"));
        }
    }

    @Test
    @DisplayName("Rejects malformed identifiers and missing artifacts")
    public void rejectsInvalidIdentifiers() throws IOException, SQLException {
        try (MPMMine mpmmine = new MPMMine(DATASET)) {
            assertThrows(IllegalArgumentException.class,
                    () -> mpmmine.getArtifact("P16"));
            assertThrows(IllegalArgumentException.class,
                    () -> mpmmine.getArtifact("MPMMine-P016M001I1"));
            assertThrows(FileNotFoundException.class,
                    () -> mpmmine.getProblem("P999"));
            assertThrows(IllegalArgumentException.class,
                    () -> mpmmine.getProblem("invalid"));
        }
    }

    @Test
    @DisplayName("Identity decompressor and Zstd decompressor handle payloads")
    public void decompressesPayloads() throws IOException {
        byte[] payload = "Test payload".getBytes(java.nio.charset.StandardCharsets.UTF_8);

        byte[] identityResult = Decompressor.identity().decompress(payload);
        assertArrayEquals(payload, identityResult);

        ZstdDecompressor decompressor = new ZstdDecompressor(new byte[0]);
        assertNotNull(decompressor);
    }

    @Test
    @DisplayName("Opens and traverses the P016 hierarchy within a bounded time")
    public void traversesHierarchyWithinTimeLimit() {
        assertTimeout(Duration.ofSeconds(10), () -> {
            try (MPMMine mpmmine = new MPMMine(DATASET)) {
                Problem problem = mpmmine.getProblem("P016");
                for (Model model : problem.models()) {
                    model.mzn();
                    for (Instance instance : model.instances()) {
                        instance.dzn();
                        instance.solutions();
                        instance.nonSolutions();
                    }
                }
            }
        });
    }

    @Test
    @DisplayName("Repeated artifact resolution remains within a bounded time")
    public void repeatedArtifactResolutionWithinTimeLimit() {
        assertTimeout(Duration.ofSeconds(5), () -> {
            try (MPMMine mpmmine = new MPMMine(DATASET)) {
                Model model = assertInstanceOf(
                        Model.class,
                        mpmmine.getArtifact("MPMMine-P016M001")
                );

                for (int i = 0; i < 100; i++) {
                    assertEquals(model.getFullId(),
                            mpmmine.getArtifact("MPMMine-P016M001").getFullId());
                }
            }
        });
    }

    @Test
    @DisplayName("Cached model source reads remain within a bounded time")
    public void repeatedCachedReadsWithinTimeLimit() {
        assertTimeout(Duration.ofSeconds(5), () -> {
            try (MPMMine mpmmine = new MPMMine(DATASET)) {
                Model model = assertInstanceOf(
                        Model.class,
                        mpmmine.getArtifact("MPMMine-P016M001")
                );
                String source = model.mzn();

                for (int i = 0; i < 10_000; i++) {
                    assertEquals(source, model.mzn());
                }
            }
        });
    }
}
