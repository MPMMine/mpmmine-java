package pl.poznan.put.cs.mpmmine;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * A MiniZinc model belonging to a benchmark problem.
 */
public final class Model implements Artifact {
    private final String id;
    private final String fullId;
    private final Backend backend;
    private final Problem problem;
    private volatile String mzn;
    private volatile List<Instance> instances;
    private volatile List<Description> descriptions;

    /**
     * Creates a model backed by the specified dataset entry.
     *
     * @param id the local model identifier
     * @param fullId the complete model identifier
     * @param backend the backend view containing model data
     * @param problem the problem that owns this model
     */
    Model(String id, String fullId, Backend backend, Problem problem) {
        this.id = Objects.requireNonNull(id);
        this.fullId = Objects.requireNonNull(fullId);
        this.backend = Objects.requireNonNull(backend);
        this.problem = Objects.requireNonNull(problem);
    }

    /** {@inheritDoc} */
    public String getId() { return id; }
    /** {@inheritDoc} */
    public String getFullId() { return fullId; }

    /**
     * Returns the problem that owns this model.
     *
     * @return the owning problem
     */
    public Problem getProblem() { return problem; }

    /**
     * Reads and caches the MiniZinc source from {@code model.mzn}.
     *
     * @return the model source
     * @throws IOException if the source cannot be read or decoded
     * @throws SQLException if the backend query fails
     */
    public String mzn() throws IOException, SQLException {
        String result = mzn;
        if (result == null) {
            synchronized (this) {
                result = mzn;
                if (result == null) {
                    result = backend.read("model.mzn");
                    mzn = result;
                }
            }
        }
        return result;
    }

    /**
     * Lists this model's instances in identifier order.
     *
     * @return an immutable list of instances
     * @throws IOException if the instance entries cannot be read
     * @throws SQLException if the backend query fails
     */
    public List<Instance> instances() throws IOException, SQLException {
        List<Instance> result = instances;
        if (result == null) {
            synchronized (this) {
                result = instances;
                if (result == null) {
                    List<Instance> discovered = new ArrayList<>();
                    for (Backend path : backend.sub("instances").glob("I*")) {
                        String instanceId = MPMMine.firstNameToken(path.getName());
                        discovered.add(new Instance(instanceId, fullId + instanceId, path, this));
                    }
                    discovered.sort(Comparator.comparing(Instance::getId));
                    result = List.copyOf(discovered);
                    instances = result;
                }
            }
        }
        return result;
    }

    /**
     * Finds an instance by its local identifier.
     *
     * @param id the instance identifier
     * @return the matching instance
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the instance cannot be accessed
     * @throws SQLException if the backend query fails
     */
    public Instance getInstance(String id) throws IOException, SQLException {
        MPMMine.validateId(id, MPMMine.instanceIdPattern());
        Backend path = MPMMine.firstMatch(
                backend.sub("instances").glob(id + "*"),
                "Instance " + id + " does not exist"
        );
        return new Instance(id, fullId + id, path, this);
    }

    /**
     * Lists descriptions directly associated with this model in identifier order.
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
                    for (Backend path : backend.sub("descriptions").glob("D*")) {
                        String descriptionId = MPMMine.firstNameToken(path.getName());
                        discovered.add(new Description(descriptionId, fullId + descriptionId, path, this, null));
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
     * Finds a description associated with this model by its local identifier.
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
        return new Description(id, fullId + id, path, this, null);
    }
}
