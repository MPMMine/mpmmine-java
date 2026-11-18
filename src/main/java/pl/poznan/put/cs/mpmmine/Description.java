package pl.poznan.put.cs.mpmmine;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Objects;

/**
 * A textual description associated with a model, an instance, or both.
 */
public final class Description implements Artifact {
    private final String id;
    private final String fullId;
    private final Backend backend;
    private final Model model;
    private final Instance instance;
    private volatile String markdown;

    /**
     * Creates a description backed by the specified dataset entry.
     *
     * @param id the local description identifier
     * @param fullId the complete description identifier
     * @param backend the backend view containing the Markdown content
     * @param model the associated model, or {@code null} if not associated
     * @param instance the associated instance, or {@code null} if not associated
     */
    Description(String id, String fullId, Backend backend, Model model, Instance instance) {
        this.id = Objects.requireNonNull(id);
        this.fullId = Objects.requireNonNull(fullId);
        this.backend = Objects.requireNonNull(backend);
        this.model = model;
        this.instance = instance;
    }

    /** {@inheritDoc} */
    public String getId() { return id; }
    /** {@inheritDoc} */
    public String getFullId() { return fullId; }

    /**
     * Returns the model associated with this description, if any.
     *
     * @return the associated model, or {@code null}
     */
    public Model model() { return model; }

    /**
     * Returns the instance associated with this description, if any.
     *
     * @return the associated instance, or {@code null}
     */
    public Instance instance() { return instance; }

    /**
     * Reads and caches this description's Markdown text.
     *
     * @return the description text
     * @throws IOException if the content cannot be read or decoded
     * @throws SQLException if the backend query fails
     */
    public String markdown() throws IOException, SQLException {
        String result = markdown;
        if (result == null) {
            synchronized (this) {
                result = markdown;
                if (result == null) {
                    result = backend.read();
                    markdown = result;
                }
            }
        }
        return result;
    }
}
