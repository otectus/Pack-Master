package com.packmaster.common.export;

import com.packmaster.common.analysis.GameDataIndex;
import com.packmaster.common.analysis.queries.RecipeQuery;
import com.packmaster.common.io.AtomicFileWriter;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Generates starter KubeJS or CraftTweaker scripts from analysis results.
 */
public class ScriptGenerator {

    public enum Format { KUBEJS, CRAFTTWEAKER }

    /**
     * Generate a script to remove orphan items (items with no recipe).
     */
    public static void generateOrphanItemsScript(GameDataIndex index, Path outputPath,
                                                  Format format, String namespace) throws IOException {
        List<ResourceLocation> orphans = RecipeQuery.itemsWithNoRecipe(index, namespace);
        StringBuilder sb = new StringBuilder();

        if (format == Format.KUBEJS) {
            sb.append("// Pack Master - Orphan Items Script (KubeJS)\n");
            sb.append("// Items that have no recipe producing them.\n");
            sb.append("// Uncomment lines to hide these items from JEI/REI.\n\n");
            sb.append("ServerEvents.recipes(event => {\n");
            for (ResourceLocation id : orphans) {
                sb.append("  // event.remove({ output: '").append(id).append("' });\n");
            }
            sb.append("});\n");
        } else {
            sb.append("// Pack Master - Orphan Items Script (CraftTweaker)\n");
            sb.append("// Items that have no recipe producing them.\n\n");
            for (ResourceLocation id : orphans) {
                sb.append("// <recipetype:minecraft:crafting>.removeByOutput(<item:").append(id).append(">);\n");
            }
        }

        AtomicFileWriter.write(outputPath, sb.toString());
    }

    /**
     * Generate a script showing duplicate recipe outputs.
     */
    public static void generateDuplicateRecipesScript(GameDataIndex index, Path outputPath,
                                                       Format format, String namespace) throws IOException {
        Map<ResourceLocation, List<ResourceLocation>> duplicates =
                RecipeQuery.duplicateRecipeOutputs(index, namespace);
        StringBuilder sb = new StringBuilder();

        if (format == Format.KUBEJS) {
            sb.append("// Pack Master - Duplicate Recipe Outputs (KubeJS)\n");
            sb.append("// Items with multiple recipes producing them.\n");
            sb.append("// Uncomment to remove specific duplicate recipes.\n\n");
            sb.append("ServerEvents.recipes(event => {\n");
            for (var entry : duplicates.entrySet()) {
                sb.append("  // ").append(entry.getKey()).append(" has ").append(entry.getValue().size()).append(" recipes:\n");
                for (ResourceLocation recipeId : entry.getValue()) {
                    sb.append("  // event.remove({ id: '").append(recipeId).append("' });\n");
                }
                sb.append("\n");
            }
            sb.append("});\n");
        } else {
            sb.append("// Pack Master - Duplicate Recipe Outputs (CraftTweaker)\n\n");
            for (var entry : duplicates.entrySet()) {
                sb.append("// ").append(entry.getKey()).append(" has ").append(entry.getValue().size()).append(" recipes:\n");
                for (ResourceLocation recipeId : entry.getValue()) {
                    sb.append("// <recipetype:minecraft:crafting>.removeByName(\"").append(recipeId).append("\");\n");
                }
                sb.append("\n");
            }
        }

        AtomicFileWriter.write(outputPath, sb.toString());
    }
}
