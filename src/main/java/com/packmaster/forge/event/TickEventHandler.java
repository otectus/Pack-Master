package com.packmaster.forge.event;

import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.common.lag.LagSessionManager;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Handles server tick events to drive lag diagnostics tick collection.
 * Early-returns with zero overhead when disabled via config.
 */
public class TickEventHandler {

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (!PackMasterConfig.DEV_MODE.get() || !PackMasterConfig.ALLOW_LAG_COMMANDS.get()) {
            return;
        }

        LagSessionManager mgr = LagSessionManager.getInstance();
        if (mgr == null) return;

        if (event.phase == TickEvent.Phase.START) {
            mgr.onServerTickStart();
        } else if (event.phase == TickEvent.Phase.END) {
            MinecraftServer server = event.getServer();
            mgr.onServerTickEnd(server);
        }
    }
}
