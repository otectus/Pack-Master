package com.packmaster;

import com.packmaster.common.analysis.GameDataIndex;
import com.packmaster.common.config.PackMasterConfig;
import com.packmaster.forge.command.PackMasterCommands;
import com.packmaster.forge.event.ReloadHandler;
import com.packmaster.forge.event.ServerLifecycleHandler;
import com.packmaster.forge.event.TickEventHandler;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(PackMaster.MOD_ID)
public class PackMaster {
    public static final String MOD_ID = "packmaster";
    public static final String MOD_NAME = "Pack Master";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public PackMaster() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, PackMasterConfig.SPEC, "packmaster.toml");

        modBus.addListener(this::onConfigLoad);
        modBus.addListener(this::onConfigReload);

        MinecraftForge.EVENT_BUS.addListener(this::onRegisterCommands);
        MinecraftForge.EVENT_BUS.register(new ServerLifecycleHandler());
        MinecraftForge.EVENT_BUS.register(new TickEventHandler());
        MinecraftForge.EVENT_BUS.register(new ReloadHandler());

        LOGGER.info("Pack Master initialized");
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        PackMasterCommands.register(event.getDispatcher(), event.getBuildContext());
    }

    private void onConfigLoad(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() != PackMasterConfig.SPEC) return;
        LOGGER.debug("Pack Master config loaded");
    }

    private void onConfigReload(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() != PackMasterConfig.SPEC) return;
        LOGGER.info("Pack Master config reloaded — invalidating caches");
        GameDataIndex.invalidate();
        // HTTP server restart on toggle: we cannot easily hot-restart here because we
        // don't hold a MinecraftServer reference from the mod-bus thread. Log a hint
        // so operators know a full /reload of the live server still takes effect for
        // cached lookups, but HTTP bind / port / token changes require a server restart.
        LOGGER.info("HTTP and lag-ring-buffer changes take effect on next server restart");
    }
}
