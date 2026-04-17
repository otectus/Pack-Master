package com.packmaster.common.io;

import com.packmaster.PackMaster;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Compresses a dump run directory into a zip file.
 */
public final class ZipCompressor {

    private ZipCompressor() {}

    /**
     * Compress a directory to a zip file.
     *
     * @param sourceDir The directory to compress
     * @param zipPath   The output zip file path
     * @return number of files compressed
     */
    public static int compress(Path sourceDir, Path zipPath) throws IOException {
        if (!Files.isDirectory(sourceDir)) {
            throw new IOException("Source is not a directory: " + sourceDir);
        }

        int[] fileCount = {0};

        try (OutputStream fos = Files.newOutputStream(zipPath);
             ZipOutputStream zos = new ZipOutputStream(fos)) {

            Files.walkFileTree(sourceDir, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    String entryName = sourceDir.relativize(file).toString().replace('\\', '/');
                    zos.putNextEntry(new ZipEntry(entryName));
                    Files.copy(file, zos);
                    zos.closeEntry();
                    fileCount[0]++;
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                    if (!dir.equals(sourceDir)) {
                        String entryName = sourceDir.relativize(dir).toString().replace('\\', '/') + "/";
                        zos.putNextEntry(new ZipEntry(entryName));
                        zos.closeEntry();
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        }

        PackMaster.LOGGER.info("Compressed {} files to {}", fileCount[0], zipPath);
        return fileCount[0];
    }
}
