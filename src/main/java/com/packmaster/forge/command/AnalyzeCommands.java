package com.packmaster.forge.command;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.packmaster.PackMaster;
import com.packmaster.common.analysis.GameDataIndex;
import com.packmaster.common.analysis.SearchEngine;
import com.packmaster.common.analysis.queries.*;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.io.AtomicFileWriter;
import com.packmaster.common.util.StableJson;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Analysis and search commands.
 *
 * /pm analyze recipes-for <item_id>
 * /pm analyze recipes-using <item_id>
 * /pm analyze orphan-items [--namespace <ns>]
 * /pm analyze orphan-entities [--namespace <ns>]
 * /pm analyze mod-stats [--sort items|blocks|recipes|total]
 * /pm analyze duplicate-recipes [--namespace <ns>]
 * /pm analyze enchantment-conflicts [--namespace <ns>]
 * /pm analyze tag-membership <entry_id> <registry_type>
 * /pm search <pattern> [--limit N]
 * /pm search --regex <pattern>
 */
public class AnalyzeCommands {

    private static final int CHAT_LIMIT = 20;

    public static LiteralArgumentBuilder<CommandSourceStack> buildAnalyze() {
        return Commands.literal("analyze")
                .then(Commands.literal("recipes-for")
                        .then(Commands.argument("item_id", StringArgumentType.string())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(
                                        ForgeRegistries.ITEMS.getKeys(), b))
                                .executes(AnalyzeCommands::recipesFor)))
                .then(Commands.literal("recipes-using")
                        .then(Commands.argument("item_id", StringArgumentType.string())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggestResource(
                                        ForgeRegistries.ITEMS.getKeys(), b))
                                .executes(AnalyzeCommands::recipesUsing)))
                .then(Commands.literal("orphan-items")
                        .executes(ctx -> orphanItems(ctx, null))
                        .then(Commands.literal("--namespace")
                                .then(Commands.argument("ns", StringArgumentType.word())
                                        .executes(ctx -> orphanItems(ctx, StringArgumentType.getString(ctx, "ns"))))))
                .then(Commands.literal("orphan-entities")
                        .executes(ctx -> orphanEntities(ctx, null))
                        .then(Commands.literal("--namespace")
                                .then(Commands.argument("ns", StringArgumentType.word())
                                        .executes(ctx -> orphanEntities(ctx, StringArgumentType.getString(ctx, "ns"))))))
                .then(Commands.literal("mod-stats")
                        .executes(ctx -> modStats(ctx, "total"))
                        .then(Commands.literal("--sort")
                                .then(Commands.argument("sort_by", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                                List.of("items", "blocks", "entities", "recipes", "total"), b))
                                        .executes(ctx -> modStats(ctx, StringArgumentType.getString(ctx, "sort_by"))))))
                .then(Commands.literal("duplicate-recipes")
                        .executes(ctx -> duplicateRecipes(ctx, null))
                        .then(Commands.literal("--namespace")
                                .then(Commands.argument("ns", StringArgumentType.word())
                                        .executes(ctx -> duplicateRecipes(ctx, StringArgumentType.getString(ctx, "ns"))))))
                .then(Commands.literal("enchantment-conflicts")
                        .executes(ctx -> enchantmentConflicts(ctx, null))
                        .then(Commands.literal("--namespace")
                                .then(Commands.argument("ns", StringArgumentType.word())
                                        .executes(ctx -> enchantmentConflicts(ctx, StringArgumentType.getString(ctx, "ns"))))))
                .then(Commands.literal("tag-membership")
                        .then(Commands.argument("entry_id", StringArgumentType.string())
                                .then(Commands.argument("registry_type", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                                List.of("items", "blocks", "entities"), b))
                                        .executes(AnalyzeCommands::tagMembership))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> buildSearch() {
        return Commands.literal("search")
                .then(Commands.literal("--regex")
                        .then(Commands.argument("pattern", StringArgumentType.greedyString())
                                .executes(ctx -> search(ctx, true))))
                .then(Commands.argument("pattern", StringArgumentType.greedyString())
                        .executes(ctx -> search(ctx, false)));
    }

    // --- Recipe queries ---

    private static int recipesFor(CommandContext<CommandSourceStack> ctx) {
        String itemIdStr = StringArgumentType.getString(ctx, "item_id");
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            ResourceLocation itemId;
            try {
                itemId = new ResourceLocation(itemIdStr);
            } catch (Exception e) {
                server.execute(() -> source.sendFailure(Component.literal(
                        "[Pack Master] Invalid resource ID: " + itemIdStr)));
                return;
            }
            GameDataIndex index = GameDataIndex.get(server);
            List<ResourceLocation> recipes = index.recipesFor(itemId);

            server.execute(() -> {
                if (recipes.isEmpty()) {
                    source.sendSuccess(() -> Component.literal("[Pack Master] No recipes produce " + itemIdStr)
                            .withStyle(ChatFormatting.YELLOW), false);
                } else {
                    source.sendSuccess(() -> Component.literal("[Pack Master] " + recipes.size() + " recipe(s) produce " + itemIdStr + ":")
                            .withStyle(ChatFormatting.GREEN), false);
                    for (int i = 0; i < Math.min(recipes.size(), CHAT_LIMIT); i++) {
                        ResourceLocation r = recipes.get(i);
                        source.sendSuccess(() -> Component.literal("  - " + r)
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                    if (recipes.size() > CHAT_LIMIT) {
                        source.sendSuccess(() -> Component.literal("  ... and " + (recipes.size() - CHAT_LIMIT) + " more")
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                }
            });
        });

        return 1;
    }

    private static int recipesUsing(CommandContext<CommandSourceStack> ctx) {
        String itemIdStr = StringArgumentType.getString(ctx, "item_id");
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            ResourceLocation itemId;
            try {
                itemId = new ResourceLocation(itemIdStr);
            } catch (Exception e) {
                server.execute(() -> source.sendFailure(Component.literal(
                        "[Pack Master] Invalid resource ID: " + itemIdStr)));
                return;
            }
            GameDataIndex index = GameDataIndex.get(server);
            List<ResourceLocation> recipes = index.recipesUsing(itemId);

            server.execute(() -> {
                if (recipes.isEmpty()) {
                    source.sendSuccess(() -> Component.literal("[Pack Master] No recipes use " + itemIdStr)
                            .withStyle(ChatFormatting.YELLOW), false);
                } else {
                    source.sendSuccess(() -> Component.literal("[Pack Master] " + recipes.size() + " recipe(s) use " + itemIdStr + ":")
                            .withStyle(ChatFormatting.GREEN), false);
                    for (int i = 0; i < Math.min(recipes.size(), CHAT_LIMIT); i++) {
                        ResourceLocation r = recipes.get(i);
                        source.sendSuccess(() -> Component.literal("  - " + r)
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                    if (recipes.size() > CHAT_LIMIT) {
                        source.sendSuccess(() -> Component.literal("  ... and " + (recipes.size() - CHAT_LIMIT) + " more")
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                }
            });
        });

        return 1;
    }

    // --- Orphan queries ---

    private static int orphanItems(CommandContext<CommandSourceStack> ctx, String namespace) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            GameDataIndex index = GameDataIndex.get(server);
            List<ResourceLocation> orphans = RecipeQuery.itemsWithNoRecipe(index, namespace);
            sendListResult(source, server, "items with no recipe", orphans);
        });

        return 1;
    }

    private static int orphanEntities(CommandContext<CommandSourceStack> ctx, String namespace) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            GameDataIndex index = GameDataIndex.get(server);
            List<ResourceLocation> orphans = OrphanQuery.entitiesWithoutSpawnEggs(index, namespace);
            sendListResult(source, server, "summonable entities without spawn eggs", orphans);
        });

        return 1;
    }

    // --- Mod stats ---

    private static int modStats(CommandContext<CommandSourceStack> ctx, String sortBy) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            GameDataIndex index = GameDataIndex.get(server);
            List<ModStatsQuery.ModContribution> stats = ModStatsQuery.modContributions(index, sortBy);

            server.execute(() -> {
                source.sendSuccess(() -> Component.literal("[Pack Master] Mod contributions (sorted by " + sortBy + "):")
                        .withStyle(ChatFormatting.GOLD), false);
                source.sendSuccess(() -> Component.literal("  Mod | Items | Blocks | Entities | Recipes | Total")
                        .withStyle(ChatFormatting.GRAY), false);

                for (int i = 0; i < Math.min(stats.size(), CHAT_LIMIT); i++) {
                    ModStatsQuery.ModContribution mc = stats.get(i);
                    source.sendSuccess(() -> Component.literal(String.format(
                            "  %s | %d | %d | %d | %d | %d",
                            mc.modId(), mc.items(), mc.blocks(), mc.entities(), mc.recipes(), mc.total()))
                            .withStyle(ChatFormatting.WHITE), false);
                }

                if (stats.size() > CHAT_LIMIT) {
                    source.sendSuccess(() -> Component.literal("  ... and " + (stats.size() - CHAT_LIMIT) + " more mods")
                            .withStyle(ChatFormatting.GRAY), false);
                }
            });
        });

        return 1;
    }

    // --- Duplicate recipes ---

    private static int duplicateRecipes(CommandContext<CommandSourceStack> ctx, String namespace) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            GameDataIndex index = GameDataIndex.get(server);
            Map<ResourceLocation, List<ResourceLocation>> duplicates =
                    RecipeQuery.duplicateRecipeOutputs(index, namespace);

            server.execute(() -> {
                if (duplicates.isEmpty()) {
                    source.sendSuccess(() -> Component.literal("[Pack Master] No duplicate recipe outputs found")
                            .withStyle(ChatFormatting.GREEN), false);
                    return;
                }

                source.sendSuccess(() -> Component.literal("[Pack Master] " + duplicates.size() +
                        " items have multiple recipes:")
                        .withStyle(ChatFormatting.GOLD), false);

                int shown = 0;
                for (var entry : duplicates.entrySet()) {
                    if (shown >= CHAT_LIMIT) break;
                    ResourceLocation outputId = entry.getKey();
                    int count = entry.getValue().size();
                    source.sendSuccess(() -> Component.literal("  " + outputId + " (" + count + " recipes)")
                            .withStyle(ChatFormatting.YELLOW), false);
                    shown++;
                }

                if (duplicates.size() > CHAT_LIMIT) {
                    source.sendSuccess(() -> Component.literal("  ... and " + (duplicates.size() - CHAT_LIMIT) + " more")
                            .withStyle(ChatFormatting.GRAY), false);
                }
            });
        });

        return 1;
    }

    // --- Enchantment conflicts ---

    private static int enchantmentConflicts(CommandContext<CommandSourceStack> ctx, String namespace) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            List<ConflictQuery.EnchantmentConflict> conflicts = ConflictQuery.enchantmentConflicts(namespace);

            server.execute(() -> {
                if (conflicts.isEmpty()) {
                    source.sendSuccess(() -> Component.literal("[Pack Master] No enchantment conflicts found")
                            .withStyle(ChatFormatting.GREEN), false);
                    return;
                }

                source.sendSuccess(() -> Component.literal("[Pack Master] " + conflicts.size() +
                        " enchantment conflict pairs:")
                        .withStyle(ChatFormatting.GOLD), false);

                for (int i = 0; i < Math.min(conflicts.size(), CHAT_LIMIT); i++) {
                    ConflictQuery.EnchantmentConflict c = conflicts.get(i);
                    source.sendSuccess(() -> Component.literal("  " + c.enchA() + " <-> " + c.enchB())
                            .withStyle(ChatFormatting.YELLOW), false);
                }

                if (conflicts.size() > CHAT_LIMIT) {
                    source.sendSuccess(() -> Component.literal("  ... and " + (conflicts.size() - CHAT_LIMIT) + " more")
                            .withStyle(ChatFormatting.GRAY), false);
                }
            });
        });

        return 1;
    }

    // --- Tag membership ---

    private static int tagMembership(CommandContext<CommandSourceStack> ctx) {
        String entryIdStr = StringArgumentType.getString(ctx, "entry_id");
        String registryType = StringArgumentType.getString(ctx, "registry_type");
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            ResourceLocation entryId;
            try {
                entryId = new ResourceLocation(entryIdStr);
            } catch (Exception e) {
                server.execute(() -> source.sendFailure(Component.literal(
                        "[Pack Master] Invalid resource ID: " + entryIdStr)));
                return;
            }
            List<ResourceLocation> tags = TagQuery.tagsFor(entryId, registryType);

            server.execute(() -> {
                if (tags.isEmpty()) {
                    source.sendSuccess(() -> Component.literal("[Pack Master] " + entryIdStr + " has no tags")
                            .withStyle(ChatFormatting.YELLOW), false);
                } else {
                    source.sendSuccess(() -> Component.literal("[Pack Master] " + entryIdStr + " belongs to " + tags.size() + " tags:")
                            .withStyle(ChatFormatting.GREEN), false);
                    for (int i = 0; i < Math.min(tags.size(), CHAT_LIMIT); i++) {
                        ResourceLocation tag = tags.get(i);
                        source.sendSuccess(() -> Component.literal("  #" + tag)
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                    if (tags.size() > CHAT_LIMIT) {
                        source.sendSuccess(() -> Component.literal("  ... and " + (tags.size() - CHAT_LIMIT) + " more")
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                }
            });
        });

        return 1;
    }

    // --- Search ---

    private static int search(CommandContext<CommandSourceStack> ctx, boolean isRegex) {
        String pattern = StringArgumentType.getString(ctx, "pattern");
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();

        CompletableFuture.runAsync(() -> {
            GameDataIndex index = GameDataIndex.get(server);
            List<SearchEngine.SearchResult> results = SearchEngine.search(
                    index, pattern, isRegex, null, null, 100);

            server.execute(() -> {
                if (results.isEmpty()) {
                    source.sendSuccess(() -> Component.literal("[Pack Master] No results for: " + pattern)
                            .withStyle(ChatFormatting.YELLOW), false);
                } else {
                    source.sendSuccess(() -> Component.literal("[Pack Master] " + results.size() + " result(s) for '" + pattern + "':")
                            .withStyle(ChatFormatting.GREEN), false);
                    for (int i = 0; i < Math.min(results.size(), CHAT_LIMIT); i++) {
                        SearchEngine.SearchResult r = results.get(i);
                        source.sendSuccess(() -> Component.literal(
                                "  [" + r.datasetType() + "] " + r.id() + " - " + r.displayName())
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                    if (results.size() > CHAT_LIMIT) {
                        source.sendSuccess(() -> Component.literal("  ... and " + (results.size() - CHAT_LIMIT) + " more")
                                .withStyle(ChatFormatting.GRAY), false);
                    }
                }
            });
        });

        return 1;
    }

    // --- Helpers ---

    private static void sendListResult(CommandSourceStack source, MinecraftServer server,
                                        String description, List<ResourceLocation> items) {
        server.execute(() -> {
            if (items.isEmpty()) {
                source.sendSuccess(() -> Component.literal("[Pack Master] No " + description + " found")
                        .withStyle(ChatFormatting.GREEN), false);
            } else {
                source.sendSuccess(() -> Component.literal("[Pack Master] " + items.size() + " " + description + ":")
                        .withStyle(ChatFormatting.GOLD), false);
                for (int i = 0; i < Math.min(items.size(), CHAT_LIMIT); i++) {
                    ResourceLocation id = items.get(i);
                    source.sendSuccess(() -> Component.literal("  - " + id)
                            .withStyle(ChatFormatting.GRAY), false);
                }
                if (items.size() > CHAT_LIMIT) {
                    source.sendSuccess(() -> Component.literal("  ... and " + (items.size() - CHAT_LIMIT) + " more")
                            .withStyle(ChatFormatting.GRAY), false);
                }
            }
        });
    }
}
