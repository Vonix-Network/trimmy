package network.vonix.trimmy.forge;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fml.event.server.FMLServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;
import network.vonix.trimmy.platform.TrimmyTicker;
import network.vonix.trimmy.platform.NoopRegionCacheHandler;

@Mod(TrimmyCore.MOD_ID)
public final class TrimmyForge {
    public TrimmyForge() {
        TrimmyCore.configure(FMLPaths.CONFIGDIR.get(), new NoopRegionCacheHandler());
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onRegisterCommands(final RegisterCommandsEvent event) {
        TrimmyCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onServerStarting(final FMLServerStartingEvent event) {
        TrimmyCore.onServerStarting();
        TrimmyTicker.start(event.getServer());
    }
}
