package com.packmaster.common.analysis.queries;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;
import net.minecraftforge.registries.tags.ITagManager;

import java.util.*;

public class TagQuery {

    public record TagInfo(ResourceLocation tagId, List<ResourceLocation> members) {}

    /**
     * Get all tags and their members for a registry type.
     *
     * @param registryType "items", "blocks", or "entities"
     */
    public static List<TagInfo> getAllTags(String registryType) {
        List<TagInfo> result = new ArrayList<>();
        switch (registryType.toLowerCase()) {
            case "items" -> collectTags(ForgeRegistries.ITEMS, result);
            case "blocks" -> collectTags(ForgeRegistries.BLOCKS, result);
            case "entities" -> collectTags(ForgeRegistries.ENTITY_TYPES, result);
        }
        result.sort(Comparator.comparing(t -> t.tagId().toString()));
        return result;
    }

    /**
     * Get all tags that a specific entry belongs to.
     */
    public static List<ResourceLocation> tagsFor(ResourceLocation entryId, String registryType) {
        List<ResourceLocation> tags = new ArrayList<>();
        switch (registryType.toLowerCase()) {
            case "items" -> findTagsForEntry(ForgeRegistries.ITEMS, entryId, tags);
            case "blocks" -> findTagsForEntry(ForgeRegistries.BLOCKS, entryId, tags);
            case "entities" -> findTagsForEntry(ForgeRegistries.ENTITY_TYPES, entryId, tags);
        }
        tags.sort(Comparator.comparing(ResourceLocation::toString));
        return tags;
    }

    private static <T> void collectTags(IForgeRegistry<T> registry, List<TagInfo> result) {
        ITagManager<T> tagManager = registry.tags();
        if (tagManager == null) return;

        tagManager.getTagNames().forEach(tagKey -> {
            var tag = tagManager.getTag(tagKey);
            if (tag == null) return;
            List<ResourceLocation> members = new ArrayList<>();
            tag.forEach(entry -> {
                ResourceLocation id = registry.getKey(entry);
                if (id != null) members.add(id);
            });
            members.sort(Comparator.comparing(ResourceLocation::toString));
            result.add(new TagInfo(tagKey.location(), members));
        });
    }

    private static <T> void findTagsForEntry(IForgeRegistry<T> registry, ResourceLocation entryId,
                                              List<ResourceLocation> tags) {
        T entry = registry.getValue(entryId);
        if (entry == null) return;

        ITagManager<T> tagManager = registry.tags();
        if (tagManager == null) return;

        tagManager.getTagNames().forEach(tagKey -> {
            var tag = tagManager.getTag(tagKey);
            if (tag != null && tag.contains(entry)) {
                tags.add(tagKey.location());
            }
        });
    }
}
