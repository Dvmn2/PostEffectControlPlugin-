package net.dvmn2.posteffectcontrolplugin.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Writes one file atomically (temp file + move). Writes carry a sequence number, so a slow
 * asynchronous write can never overwrite the result of a newer one.
 */
public final class AtomicWriter {

    private final Path target;
    private final Logger logger;
    private long lastSequence;

    public AtomicWriter(Path target, Logger logger) {
        this.target = target;
        this.logger = logger;
    }

    /**
     * Writes {@code content} unless a write with a newer or equal sequence already happened.
     * Failures are logged; the next write retries.
     */
    public synchronized void write(long sequence, String content) {
        if (sequence <= lastSequence) {
            return;
        }
        try {
            writeAtomically(target, content.getBytes(StandardCharsets.UTF_8));
            lastSequence = sequence;
        } catch (IOException ex) {
            logger.log(Level.SEVERE, "Could not save " + target.getFileName(), ex);
        }
    }

    private static void writeAtomically(Path target, byte[] data) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(temp, data);
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
