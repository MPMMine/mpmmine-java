package pl.poznan.put.cs.mpmmine;

import com.github.luben.zstd.Zstd;
import com.github.luben.zstd.ZstdCompressCtx;

import java.io.IOException;
import java.io.FileNotFoundException;
import java.nio.ByteBuffer;
import java.nio.file.LinkOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Provides access to an MPMMine dataset stored in SQLite.
 */
public final class SQLiteBackend extends Backend implements AutoCloseable {
    private static final Pattern VALID_DIR = Pattern.compile(
            "(?:problems|P\\d{3}.*|models|M\\d{3}.*|instances|I\\d{3}.*|descriptions|solutions|non solutions|docs)");
    private static final Pattern VALID_FILE = Pattern.compile(
            "(?:[^.]+\\.(?:dzn|mzn|(?:\\w{1,3}\\.)?md|json)|LICENSE|VERSION|ACKNOWLEDGMENTS\\.md)");
    private static final int ZSTD_DICTIONARY_SIZE = 512 * 1024;

    private final Connection connection;
    private final Integer parentId;
    private final Path parentPath;
    private final boolean ownsConnection;
    private final Decompressor decompressor;

    /**
     * Opens the root of an existing SQLite dataset.
     *
     * @param database path to the SQLite dataset
     * @throws SQLException if connecting to or querying the database fails
     * @throws IOException if the database's compression settings are unsupported
     */
    public SQLiteBackend(Path database) throws SQLException, IOException {
        this(connect(database), null, Path.of(""), true, null);
    }

    /**
     * Tests whether a path names an existing SQLite dataset file.
     *
     * @param path path to inspect
     * @return {@code true} if the path is a regular file ending in {@code .sqlite}
     */
    public static boolean matches(Path path) {
        return Files.isRegularFile(path) && path.getFileName().toString().endsWith(".sqlite");
    }

    /**
     * Compatibility constructor for opening an existing directory view directly.
     *
     * @param database path to the SQLite database
     * @param parentId database row id of the view's parent, or a root parent id
     * @param parentPath path represented by this view
     * @param decompressor decompressor to use, or {@code null} to load it from the database
     * @throws SQLException if connecting to or querying the database fails
     * @throws IOException if the database's compression settings are unsupported
     */
    public SQLiteBackend(String database, int parentId, String parentPath, Decompressor decompressor)
            throws SQLException, IOException {
        this(connect(Path.of(database)), parentId, Path.of(parentPath), true, decompressor);
    }

    /**
     * Creates a backend view over a connection and dataset location.
     *
     * @param connection database connection shared by this view
     * @param parentId database row id of this view, or {@code null} for the root
     * @param parentPath path represented by this view
     * @param ownsConnection whether closing this view closes the connection
     * @param suppliedDecompressor decompressor to reuse, or {@code null} to load
     *                             the database configuration
     * @throws SQLException if reading the database configuration fails
     * @throws IOException if the configured compressor is unsupported
     */
    private SQLiteBackend(Connection connection, Integer parentId, Path parentPath, boolean ownsConnection,
                          Decompressor suppliedDecompressor) throws SQLException, IOException {
        super(parentPath.getFileName() == null ? "" : parentPath.getFileName().toString());
        this.connection = Objects.requireNonNull(connection);
        this.parentId = parentId;
        this.parentPath = parentPath;
        this.ownsConnection = ownsConnection;
        this.decompressor = suppliedDecompressor == null
                ? loadDecompressor(connection)
                : suppliedDecompressor;
    }

    /**
     * Opens a direct child directory as another backend view.
     *
     * @param filename child directory name
     * @return a backend representing the child directory
     * @throws SQLException if the database query fails
     * @throws IOException if the child does not exist or is not accessible
     */
    @Override
    public Backend sub(String filename) throws SQLException, IOException {
        FileEntry child = findChild(filename);
        return new SQLiteBackend(connection, child.id(), parentPath.resolve(child.name()), false, decompressor);
    }

    /**
     * Reads a named child file as UTF-8 text.
     *
     * @param filename child file name
     * @return the decoded file contents
     * @throws SQLException if the database query fails
     * @throws IOException if the child is missing, is not a file, or cannot be decoded
     */
    @Override
    public String read(String filename) throws SQLException, IOException {
        FileEntry file = findChild(filename);
        return decode(readContent(file.id(), parentPath.resolve(file.name()).toString()));
    }

    /**
     * Reads the file represented by this backend view as UTF-8 text.
     *
     * @return the decoded file contents
     * @throws SQLException if the database query fails
     * @throws IOException if this view is the root or does not represent a file
     */
    @Override
    public String read() throws SQLException, IOException {
        if (parentId == null) {
            throw new IOException("The dataset root is a directory, not a file.");
        }
        return decode(readContent(parentId, parentPath.toString()));
    }

    /**
     * Lists direct children whose names match SQLite's GLOB pattern syntax.
     *
     * @param pattern SQLite GLOB pattern to match
     * @return matching child backend views
     * @throws SQLException if the database query fails
     */
    @Override
    public List<Backend> glob(String pattern) throws SQLException, IOException {
        List<Backend> matches = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT id, name FROM files WHERE parent IS ? AND name GLOB ?")) {
            bindParent(query, 1);
            query.setString(2, pattern);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    matches.add(new SQLiteBackend(
                            connection,
                            rows.getInt("id"),
                            parentPath.resolve(rows.getString("name")),
                            false,
                            decompressor
                    ));
                }
            }
        }
        return matches;
    }

    /**
     * Closes the database connection if this backend owns it.
     *
     * @throws SQLException if closing the connection fails
     */
    @Override
    public void close() throws SQLException {
        if (ownsConnection && !connection.isClosed()) {
            connection.close();
        }
    }

    /**
     * Looks up a direct child by its exact name.
     *
     * @param filename child name to find
     * @return the child's database id and stored name
     * @throws SQLException if the database query fails
     * @throws IOException if the child does not exist
     */
    private FileEntry findChild(String filename) throws SQLException, IOException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT id, name FROM files WHERE parent IS ? AND name = ? LIMIT 1")) {
            bindParent(query, 1);
            query.setString(2, filename);
            try (ResultSet row = query.executeQuery()) {
                if (!row.next()) {
                    throw new FileNotFoundException("Path " + parentPath.resolve(filename) + " does not exist.");
                }
                return new FileEntry(row.getInt("id"), row.getString("name"));
            }
        }
    }

    /**
     * Reads the raw content blob for a file row.
     *
     * @param id database row id
     * @param path display path used in error messages
     * @return the stored content bytes
     * @throws SQLException if the database query fails
     * @throws IOException if the row is missing or represents a directory
     */
    private byte[] readContent(int id, String path) throws SQLException, IOException {
        try (PreparedStatement query = connection.prepareStatement("SELECT content FROM files WHERE id = ? LIMIT 1")) {
            query.setInt(1, id);
            try (ResultSet row = query.executeQuery()) {
                if (!row.next()) {
                    throw new FileNotFoundException("Path " + path + " does not exist.");
                }
                byte[] content = row.getBytes("content");
                if (content == null) {
                    throw new IOException("Path " + path + " is a directory, not a file.");
                }
                return content;
            }
        }
    }

    /**
     * Decompresses content and decodes it as UTF-8.
     *
     * @param content stored file bytes
     * @return decoded file text
     * @throws IOException if decompression or character decoding fails
     */
    private String decode(byte[] content) throws IOException {
        byte[] bytes = decompressor.decompress(content);
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    }

    /**
     * Binds this view's parent row id, using SQL {@code NULL} for the dataset root.
     *
     * @param statement prepared statement to bind
     * @param parameter one-based parameter position
     * @throws SQLException if binding the parameter fails
     */
    private void bindParent(PreparedStatement statement, int parameter) throws SQLException {
        if (parentId == null) {
            statement.setNull(parameter, java.sql.Types.INTEGER);
        } else {
            statement.setInt(parameter, parentId);
        }
    }

    /**
     * Reads compression configuration and creates the matching decompressor.
     *
     * @param connection open database connection
     * @return a decompressor configured for this database
     * @throws SQLException if required compression configuration is missing
     * @throws IOException if the configured compressor is unsupported
     */
    private static Decompressor loadDecompressor(Connection connection) throws SQLException, IOException {
        String compressor;
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT value FROM config WHERE key = 'compressor'");
             ResultSet row = query.executeQuery()) {
            if (!row.next()) {
                throw new SQLException("Database is missing the compressor configuration.");
            }
            compressor = row.getString("value");
        }

        if (compressor == null) {
            return Decompressor.identity();
        }
        if (!compressor.equals("zstd")) {
            throw new IOException("Unsupported compressor in database: " + compressor);
        }

        try (PreparedStatement query = connection.prepareStatement(
                "SELECT value FROM config WHERE key = 'zstd_dict'");
             ResultSet row = query.executeQuery()) {
            if (!row.next()) {
                throw new SQLException("Database is missing its zstd dictionary.");
            }
            byte[] dictionary = row.getBytes("value");
            if (dictionary == null) {
                throw new SQLException("Database has an empty zstd dictionary.");
            }
            return new ZstdDecompressor(dictionary);
        }
    }

    /**
     * Opens a SQLite connection and applies the reader's database pragmas.
     *
     * @param database database path
     * @return the configured connection
     * @throws SQLException if connecting or configuring the database fails
     */
    private static Connection connect(Path database) throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            statement.execute("PRAGMA synchronous = OFF");
            statement.execute("PRAGMA journal_mode = TRUNCATE");
            statement.execute("PRAGMA page_size = 65536");
            statement.execute("PRAGMA temp_store = MEMORY");
        } catch (SQLException e) {
            connection.close();
            throw e;
        }
        return connection;
    }

    /**
     * Creates the dataset tables and optionally the child-name index.
     *
     * @param connection database connection to configure
     * @param createIndex whether to create the unique parent/name index
     * @throws SQLException if schema creation fails
     */
    private static void createSchema(Connection connection, boolean createIndex) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS config (
                        key TEXT NOT NULL PRIMARY KEY,
                        value TEXT
                    ) WITHOUT ROWID
                    """);
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS files (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        parent INTEGER REFERENCES files(id) ON DELETE CASCADE ON UPDATE CASCADE,
                        name TEXT NOT NULL,
                        content BLOB
                    ) STRICT
                    """);
            if (createIndex) {
                statement.execute("CREATE UNIQUE INDEX IF NOT EXISTS files_parent_name ON files(parent, name)");
            }
        }
    }

    /**
     * Imports a dataset directory. Passing {@code compress} enables zstd compression;
     * without it, contents are stored uncompressed.
     *
     * @param dataset directory containing the dataset to import
     * @param database destination SQLite database path
     * @param truncate whether to delete an existing destination before import
     * @param compress whether to compress file contents with zstd
     * @throws IOException if dataset files cannot be read or imported
     * @throws SQLException if database creation or import fails
     */
    public static void load(Path dataset, Path database, boolean truncate, boolean compress)
            throws IOException, SQLException {
        Path root = dataset.toAbsolutePath().normalize();
        Path destination = database.toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            throw new IOException("Dataset path is not a directory: " + root);
        }
        if (truncate) {
            Files.deleteIfExists(destination);
        }

        List<Path> files = getFileList(root);
        try (Connection connection = connect(destination)) {
            connection.setAutoCommit(false);
            try {
                createSchema(connection, false);
                try (PreparedStatement config = connection.prepareStatement(
                        "INSERT OR REPLACE INTO config(key, value) VALUES('compressor', ?)")) {
                    if (compress) {
                        config.setString(1, "zstd");
                    } else {
                        config.setNull(1, java.sql.Types.VARCHAR);
                    }
                    config.executeUpdate();
                }

                byte[] dictionary = compress ? trainZstdDictionary(files) : null;
                if (compress) {
                    try (PreparedStatement config = connection.prepareStatement(
                            "INSERT OR REPLACE INTO config(key, value) VALUES('zstd_dict', ?)")) {
                        config.setBytes(1, dictionary);
                        config.executeUpdate();
                    }
                }

                Map<Path, Integer> directoryIds = new HashMap<>();
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO files(parent, name, content) VALUES(?, ?, ?) RETURNING id")) {
                    for (Path path : files) {
                        Integer parent = directoryIds.get(path.getParent());
                        if (parent == null) {
                            insert.setNull(1, java.sql.Types.INTEGER);
                        } else {
                            insert.setInt(1, parent);
                        }
                        insert.setString(2, path.getFileName().toString());
                        if (Files.isDirectory(path)) {
                            insert.setNull(3, java.sql.Types.BLOB);
                        } else {
                            byte[] content = Files.readAllBytes(path);
                            insert.setBytes(3, compress ? compressZstd(content, dictionary) : content);
                        }
                        try (ResultSet row = insert.executeQuery()) {
                            if (!row.next()) {
                                throw new SQLException("Failed to insert " + path);
                            }
                            if (Files.isDirectory(path)) {
                                directoryIds.put(path, row.getInt(1));
                            }
                        }
                    }
                }

                createSchema(connection, true);
                try (Statement statement = connection.createStatement()) {
                    statement.execute("ANALYZE");
                }
                connection.commit();
            } catch (IOException | SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            }
        }
    }

    /**
     * Collects dataset entries eligible for import.
     *
     * @param root dataset root directory
     * @return paths to eligible files and directories in import order
     * @throws IOException if a directory cannot be listed
     */
    private static List<Path> getFileList(Path root) throws IOException {
        List<Path> entries = new ArrayList<>();
        collectEntries(root, entries);
        return entries;
    }

    /**
     * Recursively collects recognized files and directories below a directory.
     *
     * @param directory directory to inspect
     * @param entries destination list for discovered paths
     * @throws IOException if a directory cannot be listed
     */
    private static void collectEntries(Path directory, List<Path> entries) throws IOException {
        List<Path> children;
        try (Stream<Path> paths = Files.list(directory)) {
            children = paths.sorted(Comparator.comparing(path -> path.getFileName().toString())).toList();
        }

        List<Path> subdirectories = new ArrayList<>();
        for (Path child : children) {
            String name = child.getFileName().toString();
            if (Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) {
                if (VALID_DIR.matcher(name).matches()) {
                    subdirectories.add(child);
                    entries.add(child);
                }
            } else if (Files.isRegularFile(child) && VALID_FILE.matcher(name).matches()) {
                entries.add(child);
            }
        }
        for (Path subdirectory : subdirectories) {
            collectEntries(subdirectory, entries);
        }
    }

    /**
     * Trains a zstd dictionary using eligible small dataset files as samples.
     *
     * @param files dataset paths from which to select samples
     * @return the trained dictionary bytes
     * @throws IOException if there are no eligible samples or training fails
     */
    private static byte[] trainZstdDictionary(List<Path> files) throws IOException {
        List<byte[]> samples = new ArrayList<>();
        long totalSize = 0;
        List<Path> candidates = new ArrayList<>();
        for (Path file : files) {
            if (Files.isRegularFile(file)) {
                long size = Files.size(file);
                if (size >= 8 && size <= 16_384) {
                    candidates.add(file);
                    totalSize += size;
                }
            }
        }
        int modulo = Math.max((int) ((totalSize / (double) ZSTD_DICTIONARY_SIZE) / 128), 1);
        for (int i = 0; i < candidates.size(); i += modulo) {
            samples.add(Files.readAllBytes(candidates.get(i)));
        }
        if (samples.isEmpty()) {
            throw new IOException("Cannot train a zstd dictionary: no eligible files were found.");
        }
        byte[][] sampleArray = samples.toArray(byte[][]::new);
        byte[] dictionaryBuffer = new byte[ZSTD_DICTIONARY_SIZE];
        long dictionarySize = Zstd.trainFromBuffer(sampleArray, dictionaryBuffer);
        if (Zstd.isError(dictionarySize) || dictionarySize <= 0 || dictionarySize > dictionaryBuffer.length) {
            throw new IOException("Could not train the zstd dictionary: " + Zstd.getErrorName(dictionarySize));
        }
        return java.util.Arrays.copyOf(dictionaryBuffer, (int) dictionarySize);
    }

    /**
     * Compresses content with zstd using the supplied dictionary and maximum level.
     *
     * @param content uncompressed bytes
     * @param dictionary trained zstd dictionary
     * @return compressed bytes
     */
    private static byte[] compressZstd(byte[] content, byte[] dictionary) {
        try (ZstdCompressCtx context = new ZstdCompressCtx()) {
            context.setLevel(22);
            context.loadDict(dictionary);
            return context.compress(content);
        }
    }

    /**
     * Identifies a database file row by its id and stored name.
     *
     * @param id database row id
     * @param name stored entry name
     */
    private record FileEntry(int id, String name) {}
}
