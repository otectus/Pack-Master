package com.packmaster.forge.dumper.registry;

import com.google.common.collect.Multimap;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.packmaster.common.categorize.Categorizer;
import com.packmaster.common.categorize.ItemCategorizer;
import com.packmaster.forge.dumper.AbstractRegistryDumper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Tier;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

public class ItemDumper extends AbstractRegistryDumper<Item> {

    private final ItemCategorizer categorizer = new ItemCategorizer();

    @Override
    public String getDatasetId() { return "registries/items"; }

    @Override
    public String getDescription() {
        return "All registered items (vanilla + modded) with categorization by type. " +
               "Categories: weapon, armor, tool, food, blockitem, spawn_egg, potion, " +
               "enchanted_book, resource, bucket, dye, music_disc, boat, minecart, projectile, misc, uncategorized.";
    }

    @Override
    protected Map<ResourceLocation, Item> getEntries() {
        Map<ResourceLocation, Item> entries = new LinkedHashMap<>();
        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            entries.put(entry.getKey().location(), entry.getValue());
        }
        return entries;
    }

    @Override
    protected JsonObject serializeEntry(ResourceLocation id, Item item) {
        JsonObject json = new JsonObject();
        json.addProperty("id", id.toString());
        json.addProperty("namespace", id.getNamespace());
        json.addProperty("path", id.getPath());

        // Display name (best-effort, may not have full translation on server)
        try {
            ItemStack stack = new ItemStack(item);
            json.addProperty("display_name", stack.getHoverName().getString());
        } catch (Exception e) {
            json.addProperty("display_name", id.getPath());
        }

        // Properties
        json.addProperty("max_stack_size", item.getMaxStackSize());
        json.addProperty("max_damage", item.getMaxDamage());
        json.addProperty("is_edible", item.isEdible());
        json.addProperty("is_fireproof", item.isFireResistant());

        // Rarity
        try {
            json.addProperty("rarity", new ItemStack(item).getRarity().name());
        } catch (Exception e) {
            json.addProperty("rarity", "COMMON");
        }

        // Class info for modded content identification
        json.addProperty("item_class", item.getClass().getName());

        // Creative mode tab(s) are harder to get in 1.20.1, skip for now

        // Tags
        JsonArray tags = new JsonArray();
        try {
            ItemStack stack = new ItemStack(item);
            stack.getTags().forEach(tag -> tags.add(tag.location().toString()));
        } catch (Exception ignored) {}
        if (tags.size() > 0) {
            json.add("tags", tags);
        }

        // Enchantability
        try {
            int enchantability = item.getEnchantmentValue();
            if (enchantability > 0) {
                json.addProperty("enchantment_value", enchantability);
            }
        } catch (Exception ignored) {}

        // Attribute modifiers (weapons, armor, modded items)
        try { addAttributeModifiers(json, item); } catch (Exception ignored) {}

        // Tier info for tiered items (swords, axes, pickaxes, etc.)
        try { addTierInfo(json, item); } catch (Exception ignored) {}

        // Armor-specific info
        try { addArmorInfo(json, item); } catch (Exception ignored) {}

        return json;
    }

    @Override
    protected Categorizer<Item> getCategorizer() {
        return categorizer;
    }

    private void addAttributeModifiers(JsonObject json, Item item) {
        JsonObject allSlots = new JsonObject();

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            Multimap<Attribute, AttributeModifier> modifiers = item.getDefaultAttributeModifiers(slot);
            if (modifiers.isEmpty()) continue;

            JsonObject slotJson = new JsonObject();
            for (Map.Entry<Attribute, AttributeModifier> entry : modifiers.entries()) {
                ResourceLocation attrId = ForgeRegistries.ATTRIBUTES.getKey(entry.getKey());
                String attrName = attrId != null ? attrId.toString() : entry.getKey().getDescriptionId();
                AttributeModifier mod = entry.getValue();

                // For addition modifiers, just use the value directly.
                // For multiply_base/multiply_total, prefix with the operation name.
                if (mod.getOperation() == AttributeModifier.Operation.ADDITION) {
                    slotJson.addProperty(attrName, mod.getAmount());
                } else {
                    JsonObject modJson = new JsonObject();
                    modJson.addProperty("value", mod.getAmount());
                    modJson.addProperty("operation", mod.getOperation().name().toLowerCase(Locale.ROOT));
                    slotJson.add(attrName, modJson);
                }
            }

            if (slotJson.size() > 0) {
                allSlots.add(slot.getName(), slotJson);
            }
        }

        if (allSlots.size() > 0) {
            json.add("attribute_modifiers", allSlots);
        }
    }

    private void addTierInfo(JsonObject json, Item item) {
        if (!(item instanceof TieredItem tieredItem)) return;

        Tier tier = tieredItem.getTier();
        JsonObject tierJson = new JsonObject();
        tierJson.addProperty("harvest_level", tier.getLevel());
        tierJson.addProperty("durability", tier.getUses());
        tierJson.addProperty("speed", tier.getSpeed());
        tierJson.addProperty("attack_damage_bonus", tier.getAttackDamageBonus());
        tierJson.addProperty("enchantability", tier.getEnchantmentValue());

        try {
            Ingredient repairIngredient = tier.getRepairIngredient();
            ItemStack[] repairItems = repairIngredient.getItems();
            if (repairItems.length == 1) {
                ResourceLocation repairId = ForgeRegistries.ITEMS.getKey(repairItems[0].getItem());
                if (repairId != null) {
                    tierJson.addProperty("repair_ingredient", repairId.toString());
                }
            } else if (repairItems.length > 1) {
                JsonArray repairArray = new JsonArray();
                for (ItemStack repairStack : repairItems) {
                    ResourceLocation repairId = ForgeRegistries.ITEMS.getKey(repairStack.getItem());
                    if (repairId != null) {
                        repairArray.add(repairId.toString());
                    }
                }
                tierJson.add("repair_ingredients", repairArray);
            }
        } catch (Exception ignored) {}

        json.add("tier", tierJson);
    }

    private void addArmorInfo(JsonObject json, Item item) {
        if (!(item instanceof ArmorItem armorItem)) return;

        JsonObject armorJson = new JsonObject();
        armorJson.addProperty("slot", armorItem.getEquipmentSlot().getName());
        armorJson.addProperty("defense", armorItem.getDefense());
        armorJson.addProperty("toughness", armorItem.getToughness());
        armorJson.addProperty("knockback_resistance", armorItem.getMaterial().getKnockbackResistance());
        armorJson.addProperty("material", armorItem.getMaterial().getName());

        json.add("armor", armorJson);
    }
}
