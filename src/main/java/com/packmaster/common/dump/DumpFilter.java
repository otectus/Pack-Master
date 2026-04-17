package com.packmaster.common.dump;

import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * Filters for narrowing dump output.
 */
public class DumpFilter {
    private String namespace;
    private String pathContains;
    private String category;
    private ResourceLocation specificId;
    private final Map<String, String> extraFilters = new LinkedHashMap<>();

    public DumpFilter() {}

    public Optional<String> getNamespace() { return Optional.ofNullable(namespace); }
    public Optional<String> getPathContains() { return Optional.ofNullable(pathContains); }
    public Optional<String> getCategory() { return Optional.ofNullable(category); }
    public Optional<ResourceLocation> getSpecificId() { return Optional.ofNullable(specificId); }
    public Map<String, String> getExtraFilters() { return Collections.unmodifiableMap(extraFilters); }

    public DumpFilter withNamespace(String ns) { this.namespace = ns; return this; }
    public DumpFilter withPathContains(String pc) { this.pathContains = pc; return this; }
    public DumpFilter withCategory(String cat) { this.category = cat; return this; }
    public DumpFilter withSpecificId(ResourceLocation id) { this.specificId = id; return this; }
    public DumpFilter withExtra(String key, String value) { this.extraFilters.put(key, value); return this; }

    public boolean matchesResourceLocation(ResourceLocation rl) {
        if (specificId != null && !specificId.equals(rl)) return false;
        if (namespace != null && !rl.getNamespace().equals(namespace)) return false;
        if (pathContains != null && !rl.getPath().contains(pathContains)) return false;
        return true;
    }

    public boolean matchesCategory(String cat) {
        if (category == null) return true;
        return category.equals(cat);
    }

    public boolean isEmpty() {
        return namespace == null && pathContains == null && category == null
                && specificId == null && extraFilters.isEmpty();
    }

    @Override
    public String toString() {
        List<String> parts = new ArrayList<>();
        if (namespace != null) parts.add("namespace=" + namespace);
        if (pathContains != null) parts.add("path_contains=" + pathContains);
        if (category != null) parts.add("category=" + category);
        if (specificId != null) parts.add("id=" + specificId);
        extraFilters.forEach((k, v) -> parts.add(k + "=" + v));
        return parts.isEmpty() ? "(no filters)" : String.join(", ", parts);
    }
}
