package com.packmaster.common.analysis;

import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Unified search across all datasets by resource ID and display name.
 */
public class SearchEngine {

    /**
     * Search results.
     */
    public record SearchResult(ResourceLocation id, String displayName, String datasetType) {}

    /**
     * Search across all indexed items, blocks, and entities.
     *
     * @param query     The search pattern (literal, glob with *, or regex with --regex flag)
     * @param isRegex   Whether to treat the query as a regex
     * @param datasetType  Optional filter: "items", "blocks", "entities", or null for all
     * @param namespace Optional namespace filter
     * @param limit     Maximum results to return
     */
    public static List<SearchResult> search(GameDataIndex index, String query, boolean isRegex,
                                            String datasetType, String namespace, int limit) {
        Pattern pattern;
        try {
            if (isRegex) {
                pattern = Pattern.compile(query, Pattern.CASE_INSENSITIVE);
            } else {
                // Convert glob-like pattern to regex
                String regex = globToRegex(query);
                pattern = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
            }
        } catch (PatternSyntaxException e) {
            // Fallback to literal contains match
            String literal = Pattern.quote(query.toLowerCase());
            pattern = Pattern.compile(literal, Pattern.CASE_INSENSITIVE);
        }

        List<SearchResult> results = new ArrayList<>();
        // Dedup by (id, datasetType) so the same id can appear under blocks AND items
        // but not twice under the same dataset.
        Set<String> seen = new HashSet<>();

        if (datasetType == null || datasetType.equals("items")) {
            searchSet(index.getAllItemIds(), index, pattern, "items", namespace, limit, results, seen);
        }
        if (datasetType == null || datasetType.equals("blocks")) {
            searchSet(index.getAllBlockIds(), index, pattern, "blocks", namespace, limit, results, seen);
        }
        if (datasetType == null || datasetType.equals("entities")) {
            searchSet(index.getAllEntityIds(), index, pattern, "entities", namespace, limit, results, seen);
        }

        // Sort by ID and truncate to limit
        results.sort(Comparator.comparing(r -> r.id().toString()));
        if (results.size() > limit) {
            return results.subList(0, limit);
        }
        return results;
    }

    private static void searchSet(Set<ResourceLocation> ids, GameDataIndex index, Pattern pattern,
                                   String type, String namespace, int limit, List<SearchResult> results,
                                   Set<String> seen) {
        if (results.size() >= limit) return;

        for (ResourceLocation id : ids) {
            if (results.size() >= limit) break;
            if (namespace != null && !id.getNamespace().equals(namespace)) continue;

            String displayName = index.getDisplayName(id);
            if (pattern.matcher(id.toString()).find() ||
                    pattern.matcher(id.getPath()).find() ||
                    pattern.matcher(displayName).find()) {
                String key = type + ":" + id;
                if (seen.add(key)) {
                    results.add(new SearchResult(id, displayName, type));
                }
            }
        }
    }

    private static String globToRegex(String glob) {
        StringBuilder sb = new StringBuilder();
        for (char c : glob.toCharArray()) {
            switch (c) {
                case '*' -> sb.append(".*");
                case '?' -> sb.append(".");
                case '.' -> sb.append("\\.");
                case '(' -> sb.append("\\(");
                case ')' -> sb.append("\\)");
                case '[' -> sb.append("\\[");
                case ']' -> sb.append("\\]");
                case '{' -> sb.append("\\{");
                case '}' -> sb.append("\\}");
                case '^' -> sb.append("\\^");
                case '$' -> sb.append("\\$");
                case '|' -> sb.append("\\|");
                case '+' -> sb.append("\\+");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
