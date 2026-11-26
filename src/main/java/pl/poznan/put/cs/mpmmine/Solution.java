package pl.poznan.put.cs.mpmmine;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Objects;

/**
 * A solution or non-solution data item for a problem instance.
 */
public final class Solution implements Artifact {
    private final String id;
    private final String fullId;
    private final Backend backend;
    private final boolean isSolution;
    private final Instance instance;

    /**
     * Creates a solution entry backed by the specified dataset file.
     *
     * @param id the local solution or non-solution identifier
     * @param fullId the complete artifact identifier
     * @param backend the backend view containing the DZN content
     * @param isSolution {@code true} if this entry is a solution
     * @param instance the instance this entry belongs to
     */
    Solution(String id, String fullId, Backend backend, boolean isSolution, Instance instance) {
        this.id = Objects.requireNonNull(id);
        this.fullId = Objects.requireNonNull(fullId);
        this.backend = Objects.requireNonNull(backend);
        this.isSolution = isSolution;
        this.instance = Objects.requireNonNull(instance);
    }

    /** {@inheritDoc} */
    public String getId() { return id; }
    /** {@inheritDoc} */
    public String getFullId() { return fullId; }

    /**
     * Indicates whether this entry is a solution rather than a non-solution.
     *
     * @return {@code true} for a solution; {@code false} for a non-solution
     */
    public boolean getIsSolution() { return isSolution; }

    /**
     * Returns the instance to which this entry belongs.
     *
     * @return the owning instance
     */
    public Instance getInstance() { return instance; }

    /**
     * Reads this entry's DZN data.
     *
     * @return the DZN content
     * @throws IOException if the content cannot be read or decoded
     * @throws SQLException if the backend query fails
     */
    public String dzn() throws IOException, SQLException {
        return backend.read();
    }
}
