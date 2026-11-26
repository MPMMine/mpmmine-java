package pl.poznan.put.cs.mpmmine;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * A benchmark problem and its metadata.
 */
public final class Problem implements Artifact {
    private final String id;
    private final String name;
    private final Map<String, String> tags;
    private final Map<String, Object> features;
    private final Map<String, String> alternativeIds;
    private final List<Map<String, Object>> references;
    private final Map<String, String> links;
    private final String fullId;
    private final Backend backend;
    private volatile List<Model> models;

    /**
     * Creates a problem from manifest metadata and its backend view.
     *
     * @param id the problem identifier
     * @param name the human-readable problem name
     * @param tags the problem's tags
     * @param features the problem's feature metadata
     * @param alternativeIds alternate identifiers for the problem
     * @param references bibliographic or other reference metadata
     * @param links related external links
     * @param backend the backend view containing problem files
     */
    Problem(String id, String name, Map<String, String> tags, Map<String, Object> features,
            Map<String, String> alternativeIds, List<Map<String, Object>> references,
            Map<String, String> links, Backend backend) {
        this.id = Objects.requireNonNull(id);
        this.name = Objects.requireNonNull(name);
        this.tags = Map.copyOf(tags);
        this.features = Map.copyOf(features);
        this.alternativeIds = Map.copyOf(alternativeIds);
        this.references = List.copyOf(references);
        this.links = Map.copyOf(links);
        this.fullId = "MPMMine-" + id;
        this.backend = Objects.requireNonNull(backend);
    }

    /** {@inheritDoc} */
    public String getId() { return id; }

    /**
     * Returns the human-readable name of this problem.
     *
     * @return the problem name
     */
    public String getName() { return name; }

    /**
     * Returns the tags declared for this problem.
     *
     * @return an immutable map of tag names to values
     */
    public Map<String, String> getTags() { return tags; }

    /**
     * Returns the feature metadata declared for this problem.
     *
     * @return an immutable map of feature names to values
     */
    public Map<String, Object> getFeatures() { return features; }

    /**
     * Returns the alternative identifiers declared for this problem.
     *
     * @return an immutable map of identifier names to values
     */
    public Map<String, String> getAlternativeIds() { return alternativeIds; }

    /**
     * Returns the references declared for this problem.
     *
     * @return an immutable list of reference metadata
     */
    public List<Map<String, Object>> getReferences() { return references; }

    /**
     * Returns the links declared for this problem.
     *
     * @return an immutable map of link names to URLs
     */
    public Map<String, String> getLinks() { return links; }

    /** {@inheritDoc} */
    public String getFullId() { return fullId; }

    /**
     * Lists this problem's models in identifier order.
     *
     * @return an immutable list of models
     * @throws IOException if the model entries cannot be read
     * @throws SQLException if the backend query fails
     */
    public List<Model> getModels() throws IOException, SQLException {
        List<Model> result = models;
        if (result == null) {
            synchronized (this) {
                result = models;
                if (result == null) {
                    List<Model> discovered = new ArrayList<>();
                    for (Backend path : backend.sub("models").glob("M*")) {
                        String modelId = MPMMine.firstNameToken(path.getName());
                        discovered.add(new Model(modelId, fullId + modelId, path, this));
                    }
                    discovered.sort(Comparator.comparing(Model::getId));
                    result = List.copyOf(discovered);
                    models = result;
                }
            }
        }
        return result;
    }

    /**
     * Finds a model by its local identifier.
     *
     * @param id the model identifier
     * @return the matching model
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the model cannot be accessed
     * @throws SQLException if the backend query fails
     */
    public Model getModel(String id) throws IOException, SQLException {
        MPMMine.validateId(id, MPMMine.modelIdPattern());
        Backend modelsDirectory = backend.sub("models");
        Backend path = MPMMine.firstMatch(modelsDirectory.glob(id + "*"), "Model " + id + " does not exist");
        return new Model(id, fullId + id, path, this);
    }
}
