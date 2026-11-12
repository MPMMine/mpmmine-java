package com.mpmmine;

import java.nio.file.Path;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Command-line demonstration of reading an MPMMine SQLite dataset.
 */
public class Main {
    /**
     * Runs the demonstration for the database path supplied as the sole argument.
     *
     * @param args command-line arguments; the first argument is the database path
     * @throws IOException if dataset files cannot be read
     * @throws SQLException if a database operation fails
     */
    public static void main(String[] args) throws IOException, SQLException {
        if(args.length == 1) {
            showDataset(Path.of(args[0]));
        } else {
            System.out.println("No database path provided.");
        }
    }

    /**
     * Prints benchmark counts and sample dataset content.
     *
     * @param database the SQLite dataset path
     * @throws IOException if dataset files cannot be read
     * @throws SQLException if a database operation fails
     */
    private static void showDataset(Path database) throws IOException, SQLException {
        try (MPMMine mpmmine = new MPMMine(database)) {
            System.out.println("Available benchmarks and their statistics: ");
            for (Problem problem : mpmmine.problems()) {
                for (Model model : problem.models()) {
                    for (Instance instance : model.instances()) {
                        int solutionCount = instance.solutions().size();
                        int nonSolutionCount = instance.nonSolutions().size();
                        System.out.printf(
                                "%s: %d solutions, and %d non-solutions%n",
                                instance.fullId(),
                                solutionCount,
                                nonSolutionCount
                        );
                    }
                }
            }

            System.out.println();
            System.out.println("A reference MiniZinc model for benchmark P016M001:");
            Model model = requireArtifact(
                    mpmmine.getArtifact("MPMMine-P016M001"),
                    Model.class,
                    "MPMMine-P016M001"
            );
            System.out.println(model.mzn());

            System.out.println();
            System.out.println("Here's the problem description in natural text:");
            System.out.println(model.getDescription("D001").markdown());

            System.out.println();
            System.out.println("Here's another description read using full artifact id:");
            Description description = requireArtifact(
                    mpmmine.getArtifact("MPMMine-P016M001D002"),
                    Description.class,
                    "MPMMine-P016M001D002"
            );
            System.out.println(description.markdown());

            System.out.println();
            System.out.println("Here's I001 instance (model parameters):");
            System.out.println(model.getInstance("I001").dzn());

            Instance instance = requireArtifact(
                    mpmmine.getArtifact("MPMMine-P016M001I001"),
                    Instance.class,
                    "MPMMine-P016M001I001"
            );

            System.out.println();
            System.out.println("Here's some solutions (variable values):");
            printFirstSolutions(instance.solutions());

            System.out.println("... and non-solutions:");
            printFirstSolutions(instance.nonSolutions());
        }
    }

    /**
     * Prints up to the first three entries in a solution list.
     *
     * @param solutions the entries to print
     * @throws IOException if an entry cannot be read
     * @throws SQLException if a database operation fails
     */
    private static void printFirstSolutions(List<Solution> solutions) throws IOException, SQLException {
        for (int i = 0; i < Math.min(3, solutions.size()); i++) {
            Solution solution = solutions.get(i);
            System.out.printf("%% %s:%n%s%n", solution.fullId(), solution.dzn());
        }
    }

    /**
     * Checks that an artifact has the requested runtime type.
     *
     * @param <T> the expected artifact type
     * @param artifact the artifact to check
     * @param type the expected class
     * @param id the identifier to include in a failure message
     * @return the artifact cast to the requested type
     * @throws IllegalStateException if the artifact has a different type
     */
    private static <T> T requireArtifact(Artifact artifact, Class<T> type, String id) {
        if (!type.isInstance(artifact)) {
            throw new IllegalStateException("Artifact " + id + " is not a " + type.getSimpleName() + ".");
        }
        return type.cast(artifact);
    }
}
