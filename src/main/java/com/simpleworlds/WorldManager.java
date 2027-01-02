package com.simpleworlds;

import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Looks after every world folder inside {@code plugins/Worlds/}.
 * World keys are simply folder names, e.g. folder "skyblock" is world "skyblock".
 */
public class WorldManager {

    public static class WorldInfo {
        public final String key;
        public World.Environment environment;
        public long seed;
        public boolean hasSeed;

        public WorldInfo(String key, World.Environment environment) {
            this.key = key;
            this.environment = environment;
        }
    }

    private static final String NAME_PATTERN = "[A-Za-z0-9][A-Za-z0-9._-]{0,63}";

    private final SimpleWorlds plugin;
    private final File worldsDir;
    private final File metaFile;
    private final Map<String, WorldInfo> known = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

    public WorldManager(SimpleWorlds plugin, File worldsDir) {
        this.plugin = plugin;
        this.worldsDir = worldsDir;
        this.metaFile = new File(worldsDir, "worlds.yml");
    }

    public File getWorldsDir() {
        return worldsDir;
    }

    public File folderOf(String key) {
        return new File(worldsDir, key);
    }

    public WorldInfo getInfo(String key) {
        return key == null ? null : known.get(key);
    }

    public List<String> knownWorlds() {
        return new ArrayList<>(known.keySet());
    }

    public boolean isValidKey(String key) {
        return key != null && key.matches(NAME_PATTERN);
    }

    /**
     * Re-read worlds.yml metadata and rescan the Worlds folder.
     * Any sub-folder containing a level.dat counts as a world.
     */
    public void scan() {
        loadMetadata();
        Set<String> onDisk = new HashSet<>();
        File[] files = worldsDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory() && new File(file, "level.dat").exists()) {
                    onDisk.add(file.getName().toLowerCase(Locale.ROOT));
                    if (!known.containsKey(file.getName())) {
                        known.put(file.getName(), new WorldInfo(file.getName(), guessEnvironment(file)));
                    }
                }
            }
        }
        known.keySet().removeIf(key -> !onDisk.contains(key.toLowerCase(Locale.ROOT)));
        saveMetadata();
    }

    /** Best-effort guess for imported folders: "my_nether" -> NETHER, "my_end" -> THE_END. */
    static World.Environment guessEnvironment(File folder) {
        String name = folder.getName().toLowerCase(Locale.ROOT);
        for (String token : name.split("[^a-z0-9]+")) {
            if (token.equals("nether")) {
                return World.Environment.NETHER;
            }
            if (token.equals("end")) {
                return World.Environment.THE_END;
            }
        }
        return World.Environment.NORMAL;
    }

    /** The Bukkit world name for a folder: its path relative to the server root, e.g. "plugins/Worlds/skyblock". */
    public String bukkitNameFor(File folder) {
        try {
            Path container = Bukkit.getWorldContainer().toPath().toAbsolutePath().normalize();
            Path target = folder.toPath().toAbsolutePath().normalize();
            return container.relativize(target).toString().replace('\\', '/');
        } catch (RuntimeException e) {
            return folder.getName();
        }
    }

    public World getLoadedWorld(String key) {
        WorldInfo info = getInfo(key);
        if (info == null) {
            return null;
        }
        World byPath = Bukkit.getWorld(bukkitNameFor(folderOf(info.key)));
        if (byPath != null) {
            return byPath;
        }
        return Bukkit.getWorld(info.key);
    }

    public boolean isLoaded(String key) {
        return getLoadedWorld(key) != null;
    }

    public World loadWorld(String key) {
        WorldInfo info = getInfo(key);
        if (info == null) {
            return null;
        }
        World loaded = getLoadedWorld(info.key);
        if (loaded != null) {
            return loaded;
        }
        WorldCreator creator = new WorldCreator(bukkitNameFor(folderOf(info.key)));
        creator.environment(info.environment);
        if (info.hasSeed) {
            creator.seed(info.seed);
        }
        World world = Bukkit.createWorld(creator);
        if (world == null) {
            plugin.getLogger().warning("Failed to load world '" + info.key
                    + "'. Make sure its folder in plugins/Worlds contains level.dat and its region files.");
        }
        return world;
    }

    public World loadWorldByBukkitName(String bukkitName) {
        World world = Bukkit.getWorld(bukkitName);
        if (world != null) {
            return world;
        }
        for (WorldInfo info : known.values()) {
            if (bukkitNameFor(folderOf(info.key)).equals(bukkitName)) {
                return loadWorld(info.key);
            }
        }
        return null;
    }

    public World createWorld(String key, long seed, boolean hasSeed, World.Environment environment,
                             WorldType type, boolean generateStructures) {
        WorldCreator creator = new WorldCreator(bukkitNameFor(folderOf(key)));
        creator.environment(environment);
        if (hasSeed) {
            creator.seed(seed);
        }
        if (type != null) {
            creator.type(type);
        }
        creator.generateStructures(generateStructures);
        World world = Bukkit.createWorld(creator);
        if (world != null) {
            WorldInfo info = new WorldInfo(key, environment);
            info.seed = seed;
            info.hasSeed = hasSeed;
            known.put(key, info);
            saveMetadata();
        }
        return world;
    }

    public boolean unloadWorld(String key) {
        World world = getLoadedWorld(key);
        if (world == null) {
            return true;
        }
        // Move everyone out first so nobody is stranded in an unloaded world.
        World main = Bukkit.getWorlds().isEmpty() ? null : Bukkit.getWorlds().get(0);
        if (main != null && main != world) {
            for (Player player : new ArrayList<>(world.getPlayers())) {
                player.teleport(main.getSpawnLocation());
            }
        }
        return Bukkit.unloadWorld(world, true);
    }

    public boolean deleteWorld(String key) {
        WorldInfo info = getInfo(key);
        if (info == null) {
            return false;
        }
        if (getLoadedWorld(info.key) != null && !unloadWorld(info.key)) {
            return false;
        }
        File folder = folderOf(info.key);
        if (folder.exists() && !isInsideWorldsDir(folder)) {
            plugin.getLogger().warning("Refusing to delete folder outside plugins/Worlds: " + folder.getAbsolutePath());
            return false;
        }
        deleteTree(folder);
        known.remove(info.key);
        saveMetadata();
        return true;
    }

    private boolean isInsideWorldsDir(File folder) {
        try {
            String base = worldsDir.getCanonicalPath();
            String path = folder.getCanonicalPath();
            return path.startsWith(base + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    private static void deleteTree(File file) {
        if (!file.exists()) {
            return;
        }
        try (Stream<Path> walk = Files.walk(file.toPath())) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // best effort
                }
            });
        } catch (IOException ignored) {
            // best effort
        }
    }

    private static World.Environment parseEnvironment(String raw) {
        if (raw == null) {
            return World.Environment.NORMAL;
        }
        String value = raw.trim().toUpperCase(Locale.ROOT);
        if (value.equals("END") || value.equals("THE_END")) {
            return World.Environment.THE_END;
        }
        try {
            return World.Environment.valueOf(value);
        } catch (IllegalArgumentException e) {
            return World.Environment.NORMAL;
        }
    }

    private void loadMetadata() {
        known.clear();
        if (!metaFile.exists()) {
            return;
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(metaFile);
        for (Map<?, ?> entry : config.getMapList("worlds")) {
            Object nameValue = entry.get("name");
            if (nameValue == null) {
                continue;
            }
            String key = String.valueOf(nameValue);
            WorldInfo info = new WorldInfo(key, parseEnvironment(String.valueOf(entry.get("environment"))));
            Object seedValue = entry.get("seed");
            if (seedValue instanceof Number) {
                info.seed = ((Number) seedValue).longValue();
                info.hasSeed = true;
            }
            known.put(key, info);
        }
    }

    public void saveMetadata() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (WorldInfo info : known.values()) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("name", info.key);
            entry.put("environment", info.environment.name());
            if (info.hasSeed) {
                entry.put("seed", info.seed);
            }
            list.add(entry);
        }
        YamlConfiguration config = new YamlConfiguration();
        config.set("worlds", list);
        try {
            config.save(metaFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save worlds.yml: " + e.getMessage());
        }
    }
}
