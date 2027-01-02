package com.simpleworlds;

import org.bukkit.ChatColor;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

/**
 * SimpleWorlds - a tiny multi-world manager for Paper/Spigot/Purpur servers.
 *
 * On startup it makes sure the folder {@code plugins/Worlds/} exists.
 * Copy your own world folders into that folder, then use /worlds import
 * and /worlds load <name> in game - no server restarts needed.
 */
public class SimpleWorlds extends JavaPlugin {

    private WorldManager worldManager;
    private PortalManager portalManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        File worldsDir = new File(getDataFolder().getParentFile(), "Worlds");
        if (!worldsDir.exists() && !worldsDir.mkdirs()) {
            getLogger().severe("Could not create the worlds folder: " + worldsDir.getAbsolutePath());
        } else {
            getLogger().info("Worlds folder ready: " + worldsDir.getAbsolutePath());
        }

        this.worldManager = new WorldManager(this, worldsDir);
        this.portalManager = new PortalManager(this, worldManager);

        worldManager.scan();
        portalManager.load();

        getServer().getPluginManager().registerEvents(portalManager, this);

        PluginCommand command = getCommand("worlds");
        if (command != null) {
            WorldsCommand executor = new WorldsCommand(this, worldManager, portalManager);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        if (getConfig().getBoolean("auto-load-imported", true)) {
            for (String key : worldManager.knownWorlds()) {
                worldManager.loadWorld(key);
            }
        }
    }

    @Override
    public void onDisable() {
        if (portalManager != null) {
            portalManager.save();
        }
        if (worldManager != null) {
            worldManager.saveMetadata();
        }
    }

    public WorldManager getWorldManager() {
        return worldManager;
    }

    public PortalManager getPortalManager() {
        return portalManager;
    }

    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }
}
