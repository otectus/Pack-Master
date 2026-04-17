package com.packmaster.common.analysis.queries;

import com.packmaster.common.analysis.GameDataIndex;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class ConflictQuery {

    public record EnchantmentConflict(ResourceLocation enchA, ResourceLocation enchB) {}

    /**
     * Find all pairs of enchantments that are incompatible with each other.
     */
    public static List<EnchantmentConflict> enchantmentConflicts(String namespace) {
        List<EnchantmentConflict> conflicts = new ArrayList<>();
        List<Map.Entry<ResourceLocation, Enchantment>> enchantments = new ArrayList<>();

        for (var entry : ForgeRegistries.ENCHANTMENTS.getEntries()) {
            if (namespace != null && !entry.getKey().location().getNamespace().equals(namespace)) continue;
            enchantments.add(Map.entry(entry.getKey().location(), entry.getValue()));
        }

        // O(n^2) pairwise comparison
        for (int i = 0; i < enchantments.size(); i++) {
            for (int j = i + 1; j < enchantments.size(); j++) {
                Enchantment a = enchantments.get(i).getValue();
                Enchantment b = enchantments.get(j).getValue();
                if (!a.isCompatibleWith(b)) {
                    conflicts.add(new EnchantmentConflict(
                            enchantments.get(i).getKey(),
                            enchantments.get(j).getKey()));
                }
            }
        }

        conflicts.sort(Comparator.comparing(c -> c.enchA().toString() + c.enchB().toString()));
        return conflicts;
    }
}
