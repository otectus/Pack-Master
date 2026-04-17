package com.packmaster.forge.event;

import com.packmaster.PackMaster;
import com.packmaster.common.analysis.GameDataIndex;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Invalidates cached game-data indexes whenever the server reloads datapacks,
 * recipe manager, or tags. Without this, /pm analyze and /pm search return
 * stale results after a /reload.
 */
public class ReloadHandler {

    @SubscribeEvent
    public void onDatapackSync(OnDatapackSyncEvent event) {
        // Fires after a full /reload completes on the server.
        GameDataIndex.invalidate();
        PackMaster.LOGGER.info("GameDataIndex invalidated (datapack sync)");
    }

    @SubscribeEvent
    public void onTagsUpdated(TagsUpdatedEvent event) {
        // Tag changes invalidate anything that joined items to tags.
        GameDataIndex.invalidate();
    }
}
