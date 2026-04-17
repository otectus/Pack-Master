package com.packmaster.common.categorize;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Categorizes items based on class hierarchy, tags, and heuristics.
 */
public class ItemCategorizer implements Categorizer<Item> {

    public static final String WEAPON = "weapon";
    public static final String ARMOR = "armor";
    public static final String TOOL = "tool";
    public static final String FOOD = "food";
    public static final String BLOCK_ITEM = "blockitem";
    public static final String SPAWN_EGG = "spawn_egg";
    public static final String POTION = "potion";
    public static final String ENCHANTED_BOOK = "enchanted_book";
    public static final String RESOURCE = "resource";
    public static final String BUCKET = "bucket";
    public static final String DYE = "dye";
    public static final String MUSIC_DISC = "music_disc";
    public static final String BOAT = "boat";
    public static final String MINECART = "minecart";
    public static final String PROJECTILE = "projectile";
    public static final String MISC = "misc";
    public static final String UNCATEGORIZED = "uncategorized";

    private static final String[] KNOWN_CATEGORIES = {
            WEAPON, ARMOR, TOOL, FOOD, BLOCK_ITEM, SPAWN_EGG, POTION,
            ENCHANTED_BOOK, RESOURCE, BUCKET, DYE, MUSIC_DISC, BOAT,
            MINECART, PROJECTILE, MISC
    };

    // Memoize: a given Item's category never changes within a server session.
    // Cleared via clearCache() whenever the game-data index is invalidated
    // (datapack reload, tag update, server start).
    private static final Map<Item, String> CACHE = new ConcurrentHashMap<>();

    /** Invalidate memoized categorizations. Called from GameDataIndex.invalidate(). */
    public static void clearCache() {
        CACHE.clear();
    }

    @Override
    public String categorize(Item item) {
        String cached = CACHE.get(item);
        if (cached != null) return cached;
        String computed = categorizeImpl(item);
        CACHE.put(item, computed);
        return computed;
    }

    private String categorizeImpl(Item item) {
        // Weapons
        if (item instanceof SwordItem || item instanceof TridentItem
                || item instanceof BowItem || item instanceof CrossbowItem) {
            return WEAPON;
        }
        // Check for axe as weapon (axes are both tools and weapons, categorize as tool by default)

        // Armor
        if (item instanceof ArmorItem || item instanceof ElytraItem) {
            return ARMOR;
        }

        // Tools
        if (item instanceof DiggerItem || item instanceof ShearsItem
                || item instanceof FishingRodItem || item instanceof FlintAndSteelItem
                || item instanceof SpyglassItem || item instanceof BrushItem) {
            return TOOL;
        }

        // Food
        if (item.isEdible()) {
            return FOOD;
        }

        // Spawn eggs
        if (item instanceof SpawnEggItem) {
            return SPAWN_EGG;
        }

        // Potions
        if (item instanceof PotionItem || item instanceof ThrowablePotionItem
                || item instanceof LingeringPotionItem || item instanceof TippedArrowItem) {
            return POTION;
        }

        // Enchanted books
        if (item instanceof EnchantedBookItem) {
            return ENCHANTED_BOOK;
        }

        // Buckets
        if (item instanceof BucketItem || item instanceof MilkBucketItem) {
            return BUCKET;
        }

        // Dyes
        if (item instanceof DyeItem) {
            return DYE;
        }

        // Music discs
        if (item instanceof RecordItem) {
            return MUSIC_DISC;
        }

        // Boats
        if (item instanceof BoatItem) {
            return BOAT;
        }

        // Minecarts
        if (item instanceof MinecartItem) {
            return MINECART;
        }

        // Projectiles
        if (item instanceof ArrowItem || item instanceof SnowballItem
                || item instanceof EggItem || item instanceof EnderpearlItem
                || item instanceof ExperienceBottleItem || item instanceof FireworkRocketItem) {
            return PROJECTILE;
        }

        // Resources - check forge tags
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(item);
        if (itemId != null) {
            ItemStack stack = new ItemStack(item);
            if (isTagged(stack, Tags.Items.INGOTS) || isTagged(stack, Tags.Items.GEMS)
                    || isTagged(stack, Tags.Items.DUSTS) || isTagged(stack, Tags.Items.NUGGETS)
                    || isTagged(stack, Tags.Items.RAW_MATERIALS)) {
                return RESOURCE;
            }
        }

        // Block items
        if (item instanceof BlockItem) {
            return BLOCK_ITEM;
        }

        // Try to detect if it's something recognizable
        if (item instanceof SignItem || item instanceof HangingSignItem
                || item instanceof BannerItem || item instanceof BedItem
                || item instanceof MapItem) {
            return MISC;
        }

        return UNCATEGORIZED;
    }

    private boolean isTagged(ItemStack stack, TagKey<Item> tag) {
        try {
            return stack.is(tag);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public String[] getKnownCategories() {
        return KNOWN_CATEGORIES;
    }
}
