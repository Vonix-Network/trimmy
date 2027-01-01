package network.vonix.trimmy.neoforge;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;
import network.vonix.trimmy.platform.TrimmyTicker;

@Mod(TrimmyCore.MOD_ID)
public final class TrimmyNeoForge {
    public TrimmyNeoForge() {
        TrimmyCore.configure(FMLPaths.CONFIGDIR.get(), new NeoForgeRegionCacheHandler());
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onRegisterCommands(final RegisterCommandsEvent event) {
        TrimmyCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onServerStarting(final ServerStartingEvent event) {
        TrimmyCore.onServerStarting();
        TrimmyTicker.start(event.getServer());
    }
}
