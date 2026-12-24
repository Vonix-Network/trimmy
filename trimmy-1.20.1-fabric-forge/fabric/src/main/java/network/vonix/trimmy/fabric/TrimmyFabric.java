package network.vonix.trimmy.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;

public final class TrimmyFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        TrimmyCore.configure(FabricLoader.getInstance().getConfigDir(), new FabricRegionCacheHandler());
        ServerLifecycleEvents.SERVER_STARTING.register(server -> TrimmyCore.onServerStarting());
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> TrimmyCommand.register(dispatcher));
    }
}
