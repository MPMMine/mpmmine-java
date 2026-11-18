package pl.poznan.put.cs.mpmmine;

import com.github.luben.zstd.ZstdInputStream;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

/**
 * Decompresses zstd payloads, optionally using the database's trained dictionary.
 */
public final class ZstdDecompressor extends Decompressor {
    private final byte[] dictionary;

    /**
     * Creates a decompressor using a defensive copy of the zstd dictionary.
     *
     * @param dictionary dictionary bytes, or an empty array for dictionary-free data
     * @throws NullPointerException if {@code dictionary} is {@code null}
     */
    public ZstdDecompressor(byte[] dictionary) {
        this.dictionary = Objects.requireNonNull(dictionary).clone();
    }

    /**
     * Creates a zstd input stream, applying this instance's dictionary when present.
     *
     * @param compressed compressed payload
     * @return a stream of decompressed bytes
     * @throws IOException if the zstd stream or dictionary cannot be initialized
     */
    @Override
    public InputStream createStream(byte[] compressed) throws IOException {
        ZstdInputStream stream = new ZstdInputStream(new ByteArrayInputStream(compressed));
        try {
            if (dictionary.length > 0) {
                stream.setDict(dictionary);
            }
            return stream;
        } catch (IOException e) {
            stream.close();
            throw e;
        }
    }
}
