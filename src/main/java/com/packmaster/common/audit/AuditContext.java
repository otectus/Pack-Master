package com.packmaster.common.audit;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.file.Path;
import java.util.Set;

public class AuditContext {

    private final Path gameDir;
    private final Set<ResourceLocation> knownItems;

    public AuditContext(Path gameDir) {
        this.gameDir = gameDir;
        this.knownItems = ForgeRegistries.ITEMS.getKeys();
    }

    public Path getGameDir() { return gameDir; }

    public boolean isValidItem(String itemId) {
        ResourceLocation rl = ResourceLocation.tryParse(itemId);
        return rl != null && knownItems.contains(rl);
    }
}
