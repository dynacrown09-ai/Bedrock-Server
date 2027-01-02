package com.simpleworlds;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cross-world portals. Two ways to make one:
 * 1. Wand selection - select a rectangle with the Worlds Wand, then
 *    /worlds portal create fills it with portal blocks.
 * 2. Manual frame - build an obsidian frame and light it like a vanilla
 *    nether portal, then /worlds portal link registers the blocks near you.
 * Walking into a registered portal block teleports you to its destination.
 */
public class PortalManager implements Listener {

    public static class Portal {
        public String id;
        public String worldName;
        public int minX;
        public int minY;
        public int minZ;
        public int maxX;
        public int maxY;
        public int maxZ;
        public String destKey;
        public String destWorldName;
        public double destX;
        public double destY;
        public double destZ;
        public float destYaw;
        public float destPitch;

        public boolean contains(Location location) {
            if (location == null || location.getWorld() == null) {
                return false;
            }
            if (!location.getWorld().getName().equals(worldName)) {
                return false;
            }
            int x = location.getBlockX();
            int y = location.getBlockY();
            int z = location.getBlockZ();
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        public boolean contains(Block block) {
            return block != null && contains(block.getLocation());
        }
    }

    private static final String WAND_NAME = SimpleWorlds.color("&b&lWorlds Wand");
    private static final String ID_PATTERN = "[A-Za-z0-9_-]{1,32}";
    private static final long TELEPORT_COOLDOWN_MS = 2000L;

    private final SimpleWorlds plugin;
    private final WorldManager worlds;
    private final File file;
    private final Map<String, Portal> portals = new LinkedHashMap<>();
    private final Map<UUID, Location[]> selections = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();

    public PortalManager(SimpleWorlds plugin, WorldManager worlds) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.file = new File(worlds.getWorldsDir(), "portals.yml");
    }

    public static boolean isValidId(String id) {
        return id != null && id.matches(ID_PATTERN);
    }

    public Portal getPortal(String id) {
        return id == null ? null : portals.get(id);
    }

    public boolean hasPortal(String id) {
        return id != null && portals.containsKey(id);
    }

    public List<String> portalIds() {
        return new ArrayList<>(portals.keySet());
    }

    // ------------------------------------------------------------------ wand

    public static ItemStack createWand() {
        ItemStack wand = new ItemStack(Material.STICK);
        ItemMeta meta = wand.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(WAND_NAME);
            meta.setLore(Collections.singletonList(
                    SimpleWorlds.color("&7Left-click: point 1 | Right-click: point 2")));
            wand.setItemMeta(meta);
        }
        return wand;
    }

    public boolean isWand(ItemStack item) {
        if (item == null || item.getType() != Material.STICK || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.hasDisplayName() && WAND_NAME.equals(meta.getDisplayName());
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onWandInteract(PlayerInteractEvent event) {
        if (!isWand(event.getItem())) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.LEFT_CLICK_BLOCK && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        Location[] selection = selections.computeIfAbsent(player.getUniqueId(), key -> new Location[2]);
        Location point = clicked.getLocation();
        if (action == Action.LEFT_CLICK_BLOCK) {
            selection[0] = point;
            player.sendMessage(SimpleWorlds.color("&aPoint 1 set: &f" + format(point)));
        } else {
            selection[1] = point;
            player.sendMessage(SimpleWorlds.color("&aPoint 2 set: &f" + format(point)));
        }
        event.setCancelled(true);
        if (selection[0] != null && selection[1] != null) {
            player.sendMessage(SimpleWorlds.color("&7Selection ready - run &f/worlds portal create <id> <destWorld> [here|x,y,z]"));
        }
    }

    private static String format(Location location) {
        String world = location.getWorld() == null ? "?" : location.getWorld().getName();
        return world + " " + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ();
    }

    // ------------------------------------------------------------- teleporting

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        Location to = event.getTo();
        if (to == null) {
            return;
        }
        Location from = event.getFrom();
        if (from.getWorld() != null && from.getWorld().equals(to.getWorld())
                && from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) {
            return;
        }
        Block feet = to.getBlock();
        Portal portal = portalAt(feet);
        if (portal == null) {
            portal = portalAt(feet.getRelative(BlockFace.UP));
        }
        if (portal == null) {
            return;
        }
        Player player = event.getPlayer();
        long now = System.currentTimeMillis();
        Long last = cooldowns.get(player.getUniqueId());
        if (last != null && now - last < TELEPORT_COOLDOWN_MS) {
            return;
        }
        World destWorld = worlds.loadWorldByBukkitName(portal.destWorldName);
        if (destWorld == null) {
            player.sendMessage(SimpleWorlds.color("&cThat portal's destination world is not loaded."));
            return;
        }
        Location dest = new Location(destWorld, portal.destX, portal.destY, portal.destZ,
                portal.destYaw, portal.destPitch);
        if (portal.contains(dest)) {
            return;
        }
        cooldowns.put(player.getUniqueId(), now);
        player.teleport(dest);
        player.sendMessage(SimpleWorlds.color("&aThrough portal &f" + portal.id + "&a to &f" + portal.destKey));
    }

    /** Stop vanilla nether travel for portals we manage; we do the teleport ourselves. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onVanillaPortal(PlayerPortalEvent event) {
        Location from = event.getFrom();
        Portal portal = portalAt(from.getBlock());
        if (portal == null) {
            portal = portalAt(from.getBlock().getRelative(BlockFace.UP));
        }
        if (portal != null) {
            event.setCancelled(true);
        }
    }

    public Portal portalAt(Block block) {
        if (block == null || block.getType() != Material.NETHER_PORTAL) {
            return null;
        }
        for (Portal portal : portals.values()) {
            if (portal.contains(block)) {
                return portal;
            }
        }
        return null;
    }

    // --------------------------------------------------------------- creating

    /**
     * Create a portal from the player's wand selection.
     * Returns an error message, or null on success.
     */
    public String createFromWand(Player player, String id, String destKey, Location dest) {
        if (!isValidId(id)) {
            return "Portal id may only contain letters, numbers, _ and - (max 32 chars).";
        }
        if (portals.containsKey(id)) {
            return "A portal with id '" + id + "' already exists. Delete it first: /worlds portal delete " + id;
        }
        if (dest == null || dest.getWorld() == null) {
            return "Invalid destination.";
        }
        Location[] selection = selections.get(player.getUniqueId());
        if (selection == null || selection[0] == null || selection[1] == null) {
            return "Set both wand points first: get a wand with /worlds wand, left-click point 1 and right-click point 2.";
        }
        Location a = selection[0];
        Location b = selection[1];
        if (a.getWorld() == null || b.getWorld() == null || !a.getWorld().equals(b.getWorld())) {
            return "Both wand points must be in the same world.";
        }
        int minX = Math.min(a.getBlockX(), b.getBlockX());
        int maxX = Math.max(a.getBlockX(), b.getBlockX());
        int minY = Math.min(a.getBlockY(), b.getBlockY());
        int maxY = Math.max(a.getBlockY(), b.getBlockY());
        int minZ = Math.min(a.getBlockZ(), b.getBlockZ());
        int maxZ = Math.max(a.getBlockZ(), b.getBlockZ());

        String axis = null;
        int sizeX = maxX - minX + 1;
        int sizeZ = maxZ - minZ + 1;
        if (sizeX == 1 && sizeZ > 1) {
            axis = "Z";
        } else if (sizeZ == 1 && sizeX > 1) {
            axis = "X";
        }

        World world = a.getWorld();
        int placed = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Block block = world.getBlockAt(x, y, z);
                    if (block.getType() == Material.AIR) {
                        setPortalBlock(block, axis);
                        placed++;
                    }
                }
            }
        }
        if (placed == 0) {
            return "No air blocks inside your selection. Select the empty inside of the portal frame.";
        }

        Portal portal = basePortal(id, world.getName(), minX, minY, minZ, maxX, maxY, maxZ, destKey, dest);
        portals.put(id, portal);
        save();
        return null;
    }

    /**
     * Register portal blocks already built by hand (obsidian frame lit with flint & steel)
     * found near the player.
     * Returns an error message, or null on success.
     */
    public String linkExisting(Player player, String id, String destKey, Location dest) {
        if (!isValidId(id)) {
            return "Portal id may only contain letters, numbers, _ and - (max 32 chars).";
        }
        if (portals.containsKey(id)) {
            return "A portal with id '" + id + "' already exists. Delete it first: /worlds portal delete " + id;
        }
        if (dest == null || dest.getWorld() == null) {
            return "Invalid destination.";
        }
        Block center = player.getLocation().getBlock();
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        boolean found = false;
        for (int dx = -8; dx <= 8; dx++) {
            for (int dy = -3; dy <= 6; dy++) {
                for (int dz = -8; dz <= 8; dz++) {
                    Block block = center.getRelative(dx, dy, dz);
                    if (block.getType() != Material.NETHER_PORTAL) {
                        continue;
                    }
                    found = true;
                    minX = Math.min(minX, block.getX());
                    maxX = Math.max(maxX, block.getX());
                    minY = Math.min(minY, block.getY());
                    maxY = Math.max(maxY, block.getY());
                    minZ = Math.min(minZ, block.getZ());
                    maxZ = Math.max(maxZ, block.getZ());
                }
            }
        }
        if (!found) {
            return "No lit portal blocks found near you. Build an obsidian frame, light it with flint & steel, stand inside it, then run the command again.";
        }
        Portal portal = basePortal(id, player.getWorld().getName(), minX, minY, minZ, maxX, maxY, maxZ, destKey, dest);
        portals.put(id, portal);
        save();
        return null;
    }

    public boolean deletePortal(String id) {
        Portal portal = portals.remove(id);
        if (portal == null) {
            return false;
        }
        World world = Bukkit.getWorld(portal.worldName);
        if (world != null) {
            for (int x = portal.minX; x <= portal.maxX; x++) {
                for (int y = portal.minY; y <= portal.maxY; y++) {
                    for (int z = portal.minZ; z <= portal.maxZ; z++) {
                        Block block = world.getBlockAt(x, y, z);
                        if (block.getType() == Material.NETHER_PORTAL) {
                            block.setType(Material.AIR, false);
                        }
                    }
                }
            }
        }
        save();
        return true;
    }

    private Portal basePortal(String id, String worldName, int minX, int minY, int minZ,
                              int maxX, int maxY, int maxZ, String destKey, Location dest) {
        Portal portal = new Portal();
        portal.id = id;
        portal.worldName = worldName;
        portal.minX = minX;
        portal.minY = minY;
        portal.minZ = minZ;
        portal.maxX = maxX;
        portal.maxY = maxY;
        portal.maxZ = maxZ;
        portal.destKey = destKey;
        portal.destWorldName = dest.getWorld().getName();
        portal.destX = dest.getX();
        portal.destY = dest.getY();
        portal.destZ = dest.getZ();
        portal.destYaw = dest.getYaw();
        portal.destPitch = dest.getPitch();
        return portal;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void setPortalBlock(Block block, String axis) {
        try {
            BlockData data = Bukkit.createBlockData(Material.NETHER_PORTAL);
            if (axis != null) {
                Class<? extends Enum> axisClass = (Class<? extends Enum>) Class.forName("org.bukkit.Axis");
                Method method = data.getClass().getMethod("setAxis", axisClass);
                method.invoke(data, Enum.valueOf(axisClass, axis));
            }
            block.setBlockData(data, false);
            return;
        } catch (Exception ignored) {
            // Fall through to plain material placement.
        }
        block.setType(Material.NETHER_PORTAL, false);
    }

    // ------------------------------------------------------------ persistence

    public void load() {
        portals.clear();
        if (!file.exists()) {
            return;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = config.getConfigurationSection("portals");
        if (root == null) {
            return;
        }
        for (String id : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(id);
            if (section == null) {
                continue;
            }
            Portal portal = new Portal();
            portal.id = id;
            portal.worldName = section.getString("world", "");
            portal.minX = section.getInt("min-x");
            portal.minY = section.getInt("min-y");
            portal.minZ = section.getInt("min-z");
            portal.maxX = section.getInt("max-x");
            portal.maxY = section.getInt("max-y");
            portal.maxZ = section.getInt("max-z");
            portal.destKey = section.getString("dest-key", "");
            portal.destWorldName = section.getString("dest-world", "");
            portal.destX = section.getDouble("dest-x");
            portal.destY = section.getDouble("dest-y");
            portal.destZ = section.getDouble("dest-z");
            portal.destYaw = (float) section.getDouble("dest-yaw");
            portal.destPitch = (float) section.getDouble("dest-pitch");
            portals.put(id, portal);
        }
    }

    public void save() {
        YamlConfiguration config = new YamlConfiguration();
        for (Portal portal : portals.values()) {
            String path = "portals." + portal.id + ".";
            config.set(path + "world", portal.worldName);
            config.set(path + "min-x", portal.minX);
            config.set(path + "min-y", portal.minY);
            config.set(path + "min-z", portal.minZ);
            config.set(path + "max-x", portal.maxX);
            config.set(path + "max-y", portal.maxY);
            config.set(path + "max-z", portal.maxZ);
            config.set(path + "dest-key", portal.destKey);
            config.set(path + "dest-world", portal.destWorldName);
            config.set(path + "dest-x", portal.destX);
            config.set(path + "dest-y", portal.destY);
            config.set(path + "dest-z", portal.destZ);
            config.set(path + "dest-yaw", (double) portal.destYaw);
            config.set(path + "dest-pitch", (double) portal.destPitch);
        }
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save portals.yml: " + e.getMessage());
        }
    }
}
