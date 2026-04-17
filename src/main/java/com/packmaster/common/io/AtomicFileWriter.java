package com.packmaster.common.io;

import com.packmaster.PackMaster;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * Writes files atomically: write to temp file, then move/replace.
 */
public final class AtomicFileWriter {

    private AtomicFileWriter() {}

    /**
     * Write content to a file atomically.
     * Creates parent directories if needed.
     */
    public static void write(Path target, String content) throws IOException {
        writeBytes(target, content.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Write bytes to a file atomically with a durability barrier: the temp file
     * is force-synced to disk before the atomic rename. Without the force() call
     * a power failure between write and rename can leave either nothing or a
     * zero-length file where data was expected.
     */
    public static void writeBytes(Path target, byte[] content) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            try (FileChannel ch = FileChannel.open(temp,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE)) {
                int written = 0;
                while (written < content.length) {
                    written += ch.write(java.nio.ByteBuffer.wrap(content, written, content.length - written));
                }
                // Flush data (but not metadata — cheaper on ext4/xfs, still enough to
                // guarantee a byte-identical file on rename). Use force(true) if strict
                // metadata durability becomes important.
                ch.force(false);
            }
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                // Fallback for filesystems (e.g. some Windows network shares) that
                // don't support atomic move. Best-effort: REPLACE_EXISTING only.
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {}
            PackMaster.LOGGER.warn("Atomic write failed for {}: {}", target, e.toString());
            throw e;
        }
    }
}
