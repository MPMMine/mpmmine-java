package pl.poznan.put.cs.mpmmine;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class FileBackend extends Backend{

    public FileBackend(Path root) {

        if (Files.notExists(root)) {
            throw new IllegalArgumentException("Root path does not exist: " + root);
        }
        super(root.toString());
    }

    @Override
    public String read(String filename) throws SQLException, IOException {
        Path path = Path.of(name, filename);
        return Files.readString(path);
    }

    @Override
    public String read() throws SQLException, IOException {
        return Files.readString(Path.of(name));
    }

    @Override
    public Backend sub(String filename) {
        return new FileBackend(Path.of(name, filename));
    }

    @Override
    public List<Backend> glob(String pattern) throws IOException {
        List<Backend> matches = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(Path.of(name), pattern)) {
            for (Path file: stream) {
                matches.add(new FileBackend(file));
            }
        }
        return matches;
    }

    public static boolean matches(Path path) {
        return Files.isDirectory(path) && Files.exists(path.resolve("problems"));
    }
}
