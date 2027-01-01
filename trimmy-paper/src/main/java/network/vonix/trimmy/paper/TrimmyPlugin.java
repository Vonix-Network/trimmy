package network.vonix.trimmy.paper;

import network.vonix.trimmy.TrimmyConfig;
import network.vonix.trimmy.TrimmyCore;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class TrimmyPlugin extends JavaPlugin implements CommandExecutor {
    private PaperTrimmy trimmy;

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        final TrimmyConfig config = TrimmyConfig.load(getDataFolder().toPath());
        TrimmyCore.configure(getDataFolder().toPath(), null);
        trimmy = new PaperTrimmy(this, config);
        if (getCommand("trimmy") != null) {
            getCommand("trimmy").setExecutor(this);
        }
        // Drive the scheduler once per second (20 ticks).
        Bukkit.getScheduler().runTaskTimer(this, (Runnable) () -> trimmy.onServerTick(), 20L, 20L);
    }

    @Override
    public void onDisable() {
        if (trimmy != null) {
            trimmy.shutdown();
        }
    }

    @Override
    public boolean onCommand(final CommandSender sender, final Command command, final String label,
                             final String[] args) {
        if (!sender.hasPermission("trimmy.admin")) {
            sender.sendMessage("[Trimmy] You do not have permission to use /trimmy.");
            return true;
        }
        trimmy.execute(sender, args);
        return true;
    }
}
