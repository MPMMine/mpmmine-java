package pl.poznan.put.cs.mpmmine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Main entry point for reading an MPMMine dataset.
 */
public final class MPMMine implements AutoCloseable {
    private static final Pattern ID_PATTERN = Pattern.compile(
            "^(?:MPMMine-)?(?<problem>P\\d{3})(?<model>M\\d{3})?(?<instance>I\\d{3})?"
                    + "(?<description>D\\d{3})?(?:(?<solution>S\\d{5})|(?<nonSolution>N\\d{5}))?$");
    private static final Pattern PROBLEM_ID = Pattern.compile("^P\\d{3}$");
    private static final Pattern MODEL_ID = Pattern.compile("^M\\d{3}$");
    private static final Pattern INSTANCE_ID = Pattern.compile("^I\\d{3}$");
    private static final Pattern DESCRIPTION_ID = Pattern.compile("^D\\d{3}$");
    private static final Pattern SOLUTION_ID = Pattern.compile("^S\\d{5}$");
    private static final Pattern NON_SOLUTION_ID = Pattern.compile("^N\\d{5}$");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final Backend backend;
    private volatile String datasetVersion;
    private volatile String libraryVersion;
    private volatile List<Problem> problems;

    /**
     * Opens a dataset from its filesystem path.
     *
     * @param path path to a supported dataset database
     * @throws IOException if the database cannot be read
     * @throws SQLException if opening the database fails
     * @throws IllegalArgumentException if no backend supports the path
     */
    public MPMMine(Path path) throws IOException, SQLException {
        this(detectBackend(path));
    }

    /**
     * Creates a dataset reader using an already configured backend.
     *
     * @param backend backend representing the dataset root
     */
    public MPMMine(Backend backend) {
        this.backend = Objects.requireNonNull(backend);
    }

    /**
     * Selects a backend implementation for the supplied normalized path.
     *
     * @param path the dataset path
     * @return a backend for the dataset
     * @throws IOException if inspecting the path fails
     * @throws SQLException if opening the selected backend fails
     * @throws IllegalArgumentException if the path has no supported backend
     */
    private static Backend detectBackend(Path path) throws IOException, SQLException {
        Path normalized = expandHome(path).toAbsolutePath().normalize();
        if (SQLiteBackend.matches(normalized)) {
            return new SQLiteBackend(normalized);
        } else if (FileBackend.matches(normalized)) {
            return new FileBackend(normalized);
        }
        throw new IllegalArgumentException("Cannot detect backend for path " + path
                + "; only SQLite and File system datasets are supported.");
    }

    /**
     * Expands a leading home-directory marker in a path.
     *
     * @param path the path to expand
     * @return the path with a leading {@code ~} replaced by the user home
     */
    private static Path expandHome(Path path) {
        String value = path.toString();
        if (value.equals("~")) {
            return Path.of(System.getProperty("user.home"));
        }
        if (value.startsWith("~/") || value.startsWith("~\\")) {
            return Path.of(System.getProperty("user.home")).resolve(value.substring(2));
        }
        return path;
    }

    /**
     * Returns the dataset format version recorded in the root {@code VERSION} file.
     *
     * @return the trimmed dataset version
     * @throws IOException if the version file cannot be read
     * @throws SQLException if the backend query fails
     */
    public String datasetVersion() throws IOException, SQLException {
        String version = datasetVersion;
        if (version == null) {
            synchronized (this) {
                version = datasetVersion;
                if (version == null) {
                    version = backend.read("VERSION").strip();
                    datasetVersion = version;
                }
            }
        }
        return version;
    }

    /**
     * Returns the library version from package metadata, or the Maven project version
     * when running directly from classes.
     */
    public String libraryVersion() {
        String version = libraryVersion;
        if (version == null) {
            synchronized (this) {
                version = libraryVersion;
                if (version == null) {
                    Package libraryPackage = MPMMine.class.getPackage();
                    version = libraryPackage == null ? null : libraryPackage.getImplementationVersion();
                    if (version == null || version.isBlank()) {
                        version = "1.0-SNAPSHOT";
                    }
                    libraryVersion = version;
                }
            }
        }
        return version;
    }

    /**
     * Lists the problems in the dataset in identifier order.
     *
     * @return an immutable list of problems
     * @throws IOException if problem entries or their manifests cannot be read
     * @throws SQLException if the backend query fails
     */
    public List<Problem> problems() throws IOException, SQLException {
        List<Problem> result = problems;
        if (result == null) {
            synchronized (this) {
                result = problems;
                if (result == null) {
                    List<Problem> discovered = new ArrayList<>();
                    for (Backend path : backend.sub("problems").glob("P*")) {
                        String id = firstNameToken(path.getName());
                        discovered.add(readProblem(id, path));
                    }
                    discovered.sort(Comparator.comparing(Problem::getId));
                    result = List.copyOf(discovered);
                    problems = result;
                }
            }
        }
        return result;
    }

    /**
     * Loads a problem by its identifier.
     *
     * @param id the problem identifier
     * @return the matching problem and its manifest metadata
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the problem does not exist or its manifest is invalid
     * @throws SQLException if the backend query fails
     */
    public Problem getProblem(String id) throws IOException, SQLException {
        return readProblem(id, null);
    }

    /**
     * Checks if the provided identifiers for instance, description, solution, and non-solution are all null.
     *
     * @param instanceId the instance identifier
     * @param descriptionId the description identifier
     * @param solutionId the solution identifier
     * @param nonSolutionId the non-solution identifier
     * @return true if all identifiers are null, false otherwise
     */
    private boolean checkIfValidId(String instanceId, String descriptionId, String solutionId, String nonSolutionId) {
        return instanceId == null && descriptionId == null && solutionId == null && nonSolutionId == null;
    }

    /**
     * Returns the artifact within an instance by its local identifier.
     *
     * @param instance the instance containing the artifact
     * @param descriptionId the description identifier, or {@code null}
     * @param solutionId the solution identifier, or {@code null}
     * @param nonSolutionId the non-solution identifier, or {@code null}
     * @return the matching artifact
     * @throws IOException if the artifact cannot be accessed
     * @throws SQLException if the backend query fails
     */
    private Artifact getInstanceArtifactById(Instance instance, String descriptionId, String solutionId, String nonSolutionId) throws IOException, SQLException {
        if (descriptionId != null) {
            return instance.getDescription(descriptionId);
        }
        if (solutionId != null) {
            return instance.getSolution(solutionId);
        }
        if (nonSolutionId != null) {
            return instance.getNonSolution(nonSolutionId);
        }
        return instance;
    }
    /**
     * Resolves a complete or shortened artifact id into a Problem, Model, Instance,
     * Description, or Solution.
     *
     * @param id complete or shortened artifact identifier
     * @return the corresponding artifact
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the artifact does not exist or cannot be read
     * @throws SQLException if a backend query fails
     */
    public Artifact getArtifact(String id) throws IOException, SQLException {
        Matcher parts = ID_PATTERN.matcher(id);
        if (!parts.matches()) {
            throw invalidId(id);
        }
        String problemId = parts.group("problem");
        String modelId = parts.group("model");
        String instanceId = parts.group("instance");
        String descriptionId = parts.group("description");
        String solutionId = parts.group("solution");
        String nonSolutionId = parts.group("nonSolution");

        Problem problem = getProblem(problemId);
        if (modelId == null) {
            if (!checkIfValidId(instanceId, descriptionId, solutionId, nonSolutionId)) {
                throw invalidId(id);
            }
            return problem;
        }

        Model model = problem.getModel(modelId);
        if (instanceId != null) {
            Instance instance = model.getInstance(instanceId);
            return getInstanceArtifactById(instance, descriptionId, solutionId, nonSolutionId);
        }
        if (descriptionId != null) {
            if (solutionId != null || nonSolutionId != null) {
                throw invalidId(id);
            }
            return model.getDescription(descriptionId);
        }
        if (solutionId != null || nonSolutionId != null) {
            throw invalidId(id);
        }
        return model;
    }

    /**
     * Alias for {@link #getArtifact(String)}.
     *
     * @param id a complete or shortened artifact identifier
     * @return the artifact identified by {@code id}
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the artifact does not exist or cannot be read
     * @throws SQLException if the backend query fails
     */
    public Artifact getItem(String id) throws IOException, SQLException {
        return getArtifact(id);
    }

    /**
     * Reads and parses a problem's manifest.
     *
     * @param id the problem identifier
     * @param knownPath an already resolved backend view, or {@code null} to look
     *                  up the problem by identifier
     * @return the problem described by the manifest
     * @throws IllegalArgumentException if the identifier is invalid
     * @throws IOException if the problem does not exist or its manifest is invalid
     * @throws SQLException if the backend query fails
     */
    private Problem readProblem(String id, Backend knownPath) throws IOException, SQLException {
        if (!PROBLEM_ID.matcher(id).matches()) {
            throw invalidId(id);
        }
        try {
            Backend path = knownPath == null
                    ? firstMatch(backend.sub("problems").glob(id + "*"), "Problem " + id + " does not exist")
                    : knownPath;
            Map<String, Object> manifest = JSON.readValue(
                    path.read("manifest.json"),
                    new TypeReference<>() {}
            );
            return new Problem(
                    stringValue(manifest, "id"),
                    stringValue(manifest, "name"),
                    stringMap(manifest, "tags"),
                    objectMap(manifest, "features"),
                    stringMap(manifest, "alternative_ids"),
                    objectMapList(manifest, "references"),
                    stringMap(manifest, "links"),
                    path
            );
        } catch (java.io.FileNotFoundException | NoSuchElementException e) {
            throw new java.io.FileNotFoundException("Problem " + id + " does not exist");
        }
    }

    /**
     * Reads a required string-valued manifest field.
     *
     * @param manifest the parsed manifest
     * @param key the field name
     * @return the field's string value
     * @throws IOException if the field is missing or is not a string
     */
    private static String stringValue(Map<String, Object> manifest, String key) throws IOException {
        Object value = manifest.get(key);
        if (value instanceof String text) {
            return text;
        }
        throw new IOException("Problem manifest field '" + key + "' must be a string.");
    }

    /**
     * Reads an optional manifest field containing string values.
     *
     * @param manifest the parsed manifest
     * @param key the field name
     * @return an immutable map, or an empty map if the field is absent
     * @throws IOException if the field is not an object of string keys and values
     */
    private static Map<String, String> stringMap(Map<String, Object> manifest, String key) throws IOException {
        Object value = manifest.get(key);
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> source)) {
            throw new IOException("Problem manifest field '" + key + "' must be an object.");
        }
        java.util.HashMap<String, String> result = new java.util.HashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (!(entry.getKey() instanceof String name) || !(entry.getValue() instanceof String text)) {
                throw new IOException("Problem manifest field '" + key + "' must contain string values.");
            }
            result.put(name, text);
        }
        return Map.copyOf(result);
    }

    /**
     * Reads an optional manifest field containing arbitrary values.
     *
     * @param manifest the parsed manifest
     * @param key the field name
     * @return an immutable map, or an empty map if the field is absent
     * @throws IOException if the field is not an object with string keys
     */
    private static Map<String, Object> objectMap(Map<String, Object> manifest, String key) throws IOException {
        Object value = manifest.get(key);
        if (value == null) {
            return Map.of();
        }
        if (!(value instanceof Map<?, ?> source)) {
            throw new IOException("Problem manifest field '" + key + "' must be an object.");
        }
        java.util.HashMap<String, Object> result = new java.util.HashMap<>();
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            if (!(entry.getKey() instanceof String name)) {
                throw new IOException("Problem manifest field '" + key + "' has a non-string key.");
            }
            result.put(name, entry.getValue());
        }
        return Map.copyOf(result);
    }

    /**
     * Reads an optional manifest field containing an array of objects.
     *
     * @param manifest the parsed manifest
     * @param key the field name
     * @return an immutable list of immutable maps, or an empty list if absent
     * @throws IOException if the field is not an array of objects with string keys
     */
    private static List<Map<String, Object>> objectMapList(Map<String, Object> manifest, String key)
            throws IOException {
        Object value = manifest.get(key);
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> source)) {
            throw new IOException("Problem manifest field '" + key + "' must be an array.");
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object item : source) {
            if (!(item instanceof Map<?, ?> sourceMap)) {
                throw new IOException("Problem manifest field '" + key + "' must contain objects.");
            }
            java.util.HashMap<String, Object> entry = new java.util.HashMap<>();
            for (Map.Entry<?, ?> mapEntry : sourceMap.entrySet()) {
                if (!(mapEntry.getKey() instanceof String name)) {
                    throw new IOException("Problem manifest field '" + key + "' has a non-string key.");
                }
                entry.put(name, mapEntry.getValue());
            }
            result.add(Map.copyOf(entry));
        }
        return List.copyOf(result);
    }

    /**
     * Returns the first item in a list or throws a file-not-found exception.
     *
     * @param <T> the list element type
     * @param matches the candidate items
     * @param message the exception message if no candidates are present
     * @return the first candidate
     * @throws java.io.FileNotFoundException if the list is empty
     */
    static <T> T firstMatch(List<T> matches, String message) throws java.io.FileNotFoundException {
        if (matches.isEmpty()) {
            throw new java.io.FileNotFoundException(message);

        }
        return matches.get(0);
    }

    /**
     * Extracts the first whitespace-delimited token from an artifact name.
     *
     * @param name the artifact name
     * @return its first non-whitespace token
     * @throws IOException if the name is empty or contains only whitespace
     */
    static String firstNameToken(String name) throws IOException {
        Path fileName;
        try {
            fileName = Path.of(name.strip()).getFileName();
        } catch (InvalidPathException e) {
            throw new IOException("Invalid artifact directory name: " + name, e);
        }
        if (fileName == null || fileName.toString().isEmpty()) {
            throw new IOException("Invalid empty artifact directory name.");
        }
        return fileName.toString().strip().split("\\s+", 2)[0];
    }

    /**
     * Creates the standard exception used for malformed artifact identifiers.
     *
     * @param id the invalid identifier
     * @return an exception describing the invalid identifier
     */
    static IllegalArgumentException invalidId(String id) {
        return new IllegalArgumentException("Id " + id + " is invalid");
    }

    /**
     * Checks an identifier against its artifact-specific pattern.
     *
     * @param id the identifier to validate
     * @param pattern the required identifier pattern
     * @throws IllegalArgumentException if the identifier does not match
     */
    static void validateId(String id, Pattern pattern) {
        if (!pattern.matcher(id).matches()) {
            throw invalidId(id);
        }
    }

    /**
     * Returns the pattern used for local model identifiers.
     *
     * @return the model identifier pattern
     */
    static Pattern modelIdPattern() {
        return MODEL_ID;
    }

    /**
     * Returns the pattern used for local instance identifiers.
     *
     * @return the instance identifier pattern
     */
    static Pattern instanceIdPattern() {
        return INSTANCE_ID;
    }

    /**
     * Returns the pattern used for local description identifiers.
     *
     * @return the description identifier pattern
     */
    static Pattern descriptionIdPattern() {
        return DESCRIPTION_ID;
    }

    /**
     * Returns the pattern used for local solution identifiers.
     *
     * @return the solution identifier pattern
     */
    static Pattern solutionIdPattern() {
        return SOLUTION_ID;
    }

    /**
     * Returns the pattern used for local non-solution identifiers.
     *
     * @return the non-solution identifier pattern
     */
    static Pattern nonSolutionIdPattern() {
        return NON_SOLUTION_ID;
    }

    /**
     * Closes this dataset reader and its backend resources.
     *
     * @throws SQLException if closing the backend fails
     */
    @Override
    public void close() throws SQLException {
        backend.close();
    }
}
