package network.vonix.trimmy.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v1.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;
import network.vonix.trimmy.platform.TrimmyTicker;
import network.vonix.trimmy.platform.NoopRegionCacheHandler;

public final class TrimmyFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        TrimmyCore.configure(FabricLoader.getInstance().getConfigDir(), new NoopRegionCacheHandler());
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            TrimmyCore.onServerStarting();
            TrimmyTicker.start(server);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, dedicated) -> TrimmyCommand.register(dispatcher));
    }
}
