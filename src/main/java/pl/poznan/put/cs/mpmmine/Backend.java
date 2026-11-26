package pl.poznan.put.cs.mpmmine;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

/**
 * Provides access to files in an MPMMine dataset.
 */
public abstract class Backend implements AutoCloseable {
    protected final String name;

    /**
     * Creates a backend view with the supplied name.
     *
     * @param name the name of this backend view
     */
    protected Backend(String name) {
        this.name = name;
    }

    /**
     * Returns the name of this backend view.
     *
     * @return this view's name
     */
    public String getName() {
        return name;
    }

    /**
     * Reads a file inside this directory as UTF-8.
     *
     * @param filename name of the child file
     * @return the decoded file contents
     * @throws SQLException if the backend query fails
     * @throws IOException if the file cannot be read or decoded
     */
    public abstract String read(String filename) throws SQLException, IOException;

    /**
     * Reads the file represented by this backend as UTF-8.
     *
     * @return the decoded file contents
     * @throws SQLException if the backend query fails
     * @throws IOException if this view is not a readable file
     */
    public abstract String read() throws SQLException, IOException;

    /**
     * Opens a direct child directory.
     *
     * @param filename name of the child directory
     * @return a backend view of the child directory
     * @throws SQLException if the backend query fails
     * @throws IOException if the child cannot be opened
     */
    public abstract Backend sub(String filename) throws SQLException, IOException;

    /**
     * Lists direct children whose names match SQLite's GLOB pattern syntax.
     *
     * @param pattern pattern used to match child names
     * @return matching child backend views
     * @throws SQLException if the backend query fails
     * @throws IOException if listing the children fails
     */
    public abstract List<Backend> glob(String pattern) throws SQLException, IOException;

    /**
     * Closes resources owned by this backend.
     *
     * @throws SQLException if closing the backend fails
     */
    @Override
    public void close() throws SQLException {
    }
}
