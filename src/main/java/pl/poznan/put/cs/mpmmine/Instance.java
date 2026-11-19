package pl.poznan.put.cs.mpmmine;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * A parameter instance of a MiniZinc model.
 */
public final class Instance implements Artifact {
    private final String id;
    private final String fullId;
    private final Backend backend;
    private final Model model;
    private volatile String dzn;
    private volatile List<Description> descriptions;

    /**
     * Creates an instance backed by the specified dataset entry.
     *
     * @param id the local instance identifier
     * @param fullId the complete instance identifier
     * @param backend the backend view containing instance data
     * @param model the model that owns this instance
     */
    Instance(String id, String fullId, Backend backend, Model model) {
        this.id = Objects.requireNonNull(id);
        this.fullId = Objects.requireNonNull(fullId);
        this.backend = Objects.requireNonNull(backend);
        this.model = Objects.requireNonNull(model);
    }

    /** {@inheritDoc} */
    public String getId() { return id; }
    /** {@inheritDoc} */
    public String getFullId() { return fullId; }

    /**
     * Returns the model that owns this instance.
     *
     * @return the owning model
     */
    public Model model() { return model; }

    /**
     * Reads and caches the instance parameters from {@code instance.dzn}.
     *
     * @return the instance data in DZN format
     * @throws IOException if the data cannot be read or decoded
     * @throws SQLException if the backend query fails
     */
    public String dzn() throws IOException, SQLException {
        String result = dzn;
        if (result == null) {
            synchronized (this) {
                result = dzn;
                if (result == null) {
                    result = backend.read("instance.dzn");
                    dzn = result;
                }
            }
        }
        return result;
    }

    /**
     * Lists this instance's solutions in identifier order.
     *
     * @return an immutable list of solutions, or an empty list if no solutions
     *         directory exists
     * @throws IOException if the solution entries cannot be read
     * @throws SQLException if the backend query fails
     */
    public List<Solution> solutions() throws IOException, SQLException {
        try {
            List<Solution> discovered = new ArrayList<>();
            for (Backend path : backend.sub("solutions").glob("S*.dzn")) {
                String solutionId = MPMMine.firstNameToken(path.getName());
                discovered.add(new Solution(solutionId, fullId + solutionId, path, true, this));
            }
            discovered.sort(Comparator.comparing(Solution::getId));
            return List.copyOf(discovered);
        } catch (FileNotFoundException _) {
            return List.of();
        }
    }

    /**
     * Finds a solution by its local identifier.
     *
     * @param id the solution identifier
     * @return the matching solution
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the solution cannot be accessed
     * @throws SQLException if the backend query fails
     */
    public Solution getSolution(String id) throws IOException, SQLException {
        MPMMine.validateId(id, MPMMine.solutionIdPattern());
        Backend path = MPMMine.firstMatch(
                backend.sub("solutions").glob(id + "*"),
                "Solution " + id + " does not exist"
        );
        return new Solution(id, fullId + id, path, true, this);
    }

    /**
     * Lists this instance's non-solutions in identifier order.
     *
     * @return an immutable list of non-solutions, or an empty list if no
     *         non-solutions directory exists
     * @throws IOException if the non-solution entries cannot be read
     * @throws SQLException if the backend query fails
     */
    public List<Solution> nonSolutions() throws IOException, SQLException {
        try {
            List<Solution> discovered = new ArrayList<>();
            for (Backend path : backend.sub("non solutions").glob("N*.dzn")) {
                String nonSolutionId = MPMMine.firstNameToken(path.getName());
                discovered.add(new Solution(nonSolutionId, fullId + nonSolutionId, path, false, this));
            }
            discovered.sort(Comparator.comparing(Solution::getId));
            return List.copyOf(discovered);
        } catch (FileNotFoundException _) {
            return List.of();
        }
    }

    /**
     * Finds a non-solution by its local identifier.
     *
     * @param id the non-solution identifier
     * @return the matching non-solution
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the non-solution cannot be accessed
     * @throws SQLException if the backend query fails
     */
    public Solution getNonSolution(String id) throws IOException, SQLException {
        MPMMine.validateId(id, MPMMine.nonSolutionIdPattern());
        Backend path = MPMMine.firstMatch(
                backend.sub("non solutions").glob(id + "*"),
                "Non-solution " + id + " does not exist"
        );
        return new Solution(id, fullId + id, path, false, this);
    }

    /**
     * Lists descriptions associated with this instance in identifier order.
     *
     * @return an immutable list of descriptions
     * @throws IOException if the description entries cannot be read
     * @throws SQLException if the backend query fails
     */
    public List<Description> descriptions() throws IOException, SQLException {
        List<Description> result = descriptions;
        if (result == null) {
            synchronized (this) {
                result = descriptions;
                if (result == null) {
                    List<Description> discovered = new ArrayList<>();
                    for (Backend path : backend.sub("descriptions").glob("D*.md")) {
                        String descriptionId = MPMMine.firstNameToken(path.getName());
                        discovered.add(new Description(
                                descriptionId, fullId + descriptionId, path, model, this
                        ));
                    }
                    discovered.sort(Comparator.comparing(Description::getId));
                    result = List.copyOf(discovered);
                    descriptions = result;
                }
            }
        }
        return result;
    }

    /**
     * Finds a description associated with this instance by its local identifier.
     *
     * @param id the description identifier
     * @return the matching description
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the description cannot be accessed
     * @throws SQLException if the backend query fails
     */
    public Description getDescription(String id) throws IOException, SQLException {
        MPMMine.validateId(id, MPMMine.descriptionIdPattern());
        Backend path = MPMMine.firstMatch(
                backend.sub("descriptions").glob(id + "*"),
                "Description " + id + " does not exist"
        );
        return new Description(id, fullId + id, path, model, this);
    }
}
