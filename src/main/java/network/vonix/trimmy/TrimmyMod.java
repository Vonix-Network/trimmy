package network.vonix.trimmy;

import network.vonix.trimmy.command.TrimmyCommand;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Trimmy — Vonix Network's own server-side world trim mod (inspired by Chunky and
 * MCA Selector) with built-in protection for Flan, Open Parties and Claims, FTB Chunks
 * and ClaimChunk claims.
 */
@Mod(TrimmyMod.MOD_ID)
public final class TrimmyMod {
    public static final String MOD_ID = "trimmy";
    public static final String VERSION = "0.1.1";
    private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static TrimmyMod instance;

    private TrimmyConfig config;

    public TrimmyMod() {
        instance = this;
        this.config = TrimmyConfig.load(FMLPaths.CONFIGDIR.get());
        MinecraftForge.EVENT_BUS.register(this);
    }

    public static TrimmyMod get() {
        return instance;
    }

    public TrimmyConfig getConfig() {
        return config;
    }

    @SubscribeEvent
    public void onServerStarting(final ServerStartingEvent event) {
        config.reload();
        LOGGER.info("Trimmy {} ready (threshold={} ticks, confirmTimeout={}s)",
                VERSION, config.getInhabitedTimeTicks(), config.getConfirmTimeoutSeconds());
    }

    @SubscribeEvent
    public void onRegisterCommands(final RegisterCommandsEvent event) {
        TrimmyCommand.register(event.getDispatcher());
    }
}
