package com.packmaster.common.util;

import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Converts resource locations to filesystem-safe paths.
 * namespace:path/to/thing -> namespace/path/to/thing.json
 */
public final class PathSanitizer {

    private PathSanitizer() {}

    /**
     * Convert a ResourceLocation to a filesystem-safe relative path.
     * E.g., "minecraft:diamond_sword" -> "minecraft/diamond_sword.json"
     * E.g., "minecraft:recipes/crafting/stick" -> "minecraft/recipes/crafting/stick.json"
     */
    public static Path toPath(ResourceLocation rl) {
        return toPath(rl, ".json");
    }

    public static Path toPath(ResourceLocation rl, String extension) {
        String namespace = sanitize(rl.getNamespace());
        String path = sanitize(rl.getPath());
        return Path.of(namespace, path + extension);
    }

    /**
     * Convert a ResourceLocation to a flat filename.
     * E.g., "minecraft:diamond_sword" -> "minecraft__diamond_sword.json"
     */
    public static String toFlatFilename(ResourceLocation rl) {
        return sanitize(rl.getNamespace()) + "__" + sanitize(rl.getPath()).replace('/', '_') + ".json";
    }

    /**
     * Convert a ResourceLocation to a safe string for use as a directory/file name.
     * Replaces colons with double underscores, keeps slashes for path segments.
     */
    public static String toSafeString(ResourceLocation rl) {
        return sanitize(rl.getNamespace()) + "__" + sanitize(rl.getPath()).replace('/', '_');
    }

    /**
     * Sanitize a single path component: replace illegal filesystem characters
     * and refuse directory-traversal segments.
     */
    public static String sanitize(String component) {
        String s = component
                .replace(':', '_')
                .replace('\\', '_')
                .replace('?', '_')
                .replace('*', '_')
                .replace('"', '_')
                .replace('<', '_')
                .replace('>', '_')
                .replace('|', '_');
        // Refuse traversal segments. A segment of "." or ".." (or any trailing-dot
        // variant that Windows collapses) is replaced with underscores rather than
        // allowed to escape the dump directory.
        if (s.equals(".") || s.equals("..")) {
            return "_" + s.substring(1);
        }
        // Any segment consisting only of dots is suspicious on Windows.
        if (!s.isEmpty() && s.chars().allMatch(c -> c == '.')) {
            return "_dots";
        }
        return s;
    }

    /**
     * Resolve {@code candidate} against {@code root} and ensure the result stays
     * inside {@code root} after normalization. Throws IOException if the candidate
     * would escape (e.g. via absolute path or ".." traversal).
     *
     * The returned path is normalized and absolute (or at least resolved against root).
     */
    public static Path assertWithinRoot(Path root, Path candidate) throws IOException {
        Path rootNorm = root.toAbsolutePath().normalize();
        Path resolved = (candidate.isAbsolute() ? candidate : rootNorm.resolve(candidate))
                .toAbsolutePath()
                .normalize();
        if (!resolved.startsWith(rootNorm)) {
            throw new IOException("Refusing path outside root: " + candidate + " (root: " + rootNorm + ")");
        }
        return resolved;
    }
}
