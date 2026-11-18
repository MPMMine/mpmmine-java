package pl.poznan.put.cs.mpmmine;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Decompresses a stored file payload.
 */
public abstract class Decompressor {
    /**
     * Creates a stream that reads the decompressed bytes of a payload.
     *
     * @param compressed the stored payload
     * @return a stream of decompressed bytes
     * @throws IOException if the stream cannot be created or read
     */
    public abstract InputStream createStream(byte[] compressed) throws IOException;

    /**
     * Decompresses a payload fully into memory.
     *
     * @param compressed the stored payload
     * @return the decompressed bytes
     * @throws IOException if decompression fails
     */
    public byte[] decompress(byte[] compressed) throws IOException {
        try (InputStream stream = createStream(compressed)) {
            return stream.readAllBytes();
        }
    }

    /**
     * Creates a decompressor for payloads that are stored without compression.
     *
     * @return an identity decompressor
     */
    static Decompressor identity() {
        return new Decompressor() {
            /**
             * Wraps the payload in a byte-array input stream.
             *
             * @param compressed the uncompressed payload
             * @return a stream over the supplied bytes
             */
            @Override
            public InputStream createStream(byte[] compressed) {
                return new ByteArrayInputStream(compressed);
            }
        };
    }
}
