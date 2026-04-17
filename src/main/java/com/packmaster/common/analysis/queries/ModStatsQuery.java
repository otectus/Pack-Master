package com.packmaster.common.analysis.queries;

import com.packmaster.common.analysis.GameDataIndex;

import java.util.*;

public class ModStatsQuery {

    public record ModContribution(String modId, int items, int blocks, int entities, int recipes, int total) {}

    /**
     * Get mod contribution statistics, sorted by the specified field.
     */
    public static List<ModContribution> modContributions(GameDataIndex index, String sortBy) {
        List<ModContribution> contributions = new ArrayList<>();
        for (var entry : index.getModCounts().entrySet()) {
            int[] c = entry.getValue();
            int total = c[0] + c[1] + c[2] + c[3];
            contributions.add(new ModContribution(entry.getKey(), c[0], c[1], c[2], c[3], total));
        }

        Comparator<ModContribution> cmp = switch (sortBy != null ? sortBy.toLowerCase() : "total") {
            case "items" -> Comparator.comparingInt(ModContribution::items);
            case "blocks" -> Comparator.comparingInt(ModContribution::blocks);
            case "entities" -> Comparator.comparingInt(ModContribution::entities);
            case "recipes" -> Comparator.comparingInt(ModContribution::recipes);
            default -> Comparator.comparingInt(ModContribution::total);
        };

        contributions.sort(cmp.reversed());
        return contributions;
    }
}
