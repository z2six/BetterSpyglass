package net.z2six.betterspyglass;


import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.z2six.betterspyglass.stream.BetterSpyglassNetwork;
import net.z2six.betterspyglass.stream.SpyglassDebugHud;
import net.z2six.betterspyglass.stream.SpyglassFogController;
import net.z2six.betterspyglass.stream.SpyglassFogCommand;
import net.z2six.betterspyglass.stream.SpyglassStreamManager;

@Mod(Constants.MOD_ID)
public class BetterSpyglass {

    public BetterSpyglass(IEventBus eventBus) {
        Constants.LOG.info("Hello NeoForge world!");
        CommonClass.init();
        eventBus.addListener(BetterSpyglassNetwork::register);
        NeoForge.EVENT_BUS.addListener(SpyglassStreamManager::onServerTick);
        NeoForge.EVENT_BUS.addListener(SpyglassStreamManager::onPlayerLoggedOut);
        NeoForge.EVENT_BUS.addListener(SpyglassStreamManager::onPlayerChangedDimension);
        NeoForge.EVENT_BUS.addListener(SpyglassStreamManager::onPlayerRespawn);
        NeoForge.EVENT_BUS.addListener(SpyglassFogCommand::register);
        NeoForge.EVENT_BUS.addListener(SpyglassFogCommand::onPlayerLoggedIn);
        if (FMLEnvironment.dist.isClient()) {
            NeoForge.EVENT_BUS.addListener(SpyglassDebugHud::onRenderGuiLayer);
            NeoForge.EVENT_BUS.addListener(SpyglassFogController::onRenderFog);
        }
    }
}
