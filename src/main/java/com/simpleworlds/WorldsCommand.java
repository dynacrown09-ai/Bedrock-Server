package com.simpleworlds;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class WorldsCommand implements CommandExecutor, TabCompleter {

    private final SimpleWorlds plugin;
    private final WorldManager worlds;
    private final PortalManager portals;

    public WorldsCommand(SimpleWorlds plugin, WorldManager worlds, PortalManager portals) {
        this.plugin = plugin;
        this.worlds = worlds;
        this.portals = portals;
    }

    private void msg(CommandSender sender, String message) {
        sender.sendMessage(SimpleWorlds.color("&b[Worlds] &r" + message));
    }

    private boolean requireAdmin(CommandSender sender) {
        if (!sender.hasPermission("simpleworlds.admin")) {
            msg(sender, "&cYou don't have permission for that (simpleworlds.admin).");
            return false;
        }
        return true;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "help":
                sendHelp(sender);
                break;
            case "list":
                listWorlds(sender);
                break;
            case "create":
                createWorld(sender, args);
                break;
            case "import":
                importWorlds(sender);
                break;
            case "load":
                loadWorld(sender, args);
                break;
            case "unload":
                unloadWorld(sender, args);
                break;
            case "tp":
            case "teleport":
                teleport(sender, args);
                break;
            case "delete":
            case "remove":
                deleteWorld(sender, args);
                break;
            case "wand":
                giveWand(sender);
                break;
            case "portal":
                portalCommand(sender, args);
                break;
            default:
                msg(sender, "&cUnknown sub-command: &f" + args[0]);
                sendHelp(sender);
                break;
        }
        return true;
    }

    private void sendHelp(CommandSender sender) {
        msg(sender, "&e&lSimpleWorlds help");
        msg(sender, "&b/worlds list &7- list all your worlds");
        msg(sender, "&b/worlds create <name> [seed] [normal|nether|end] [flat] &7- create a new world");
        msg(sender, "&b/worlds import &7- rescan plugins/Worlds for world folders you copied in");
        msg(sender, "&b/worlds load <name> &7- load a world");
        msg(sender, "&b/worlds tp <name> [player] &7- teleport to a world");
        msg(sender, "&b/worlds unload <name> &7- unload a world");
        msg(sender, "&b/worlds delete <name> confirm &7- delete a world forever");
        msg(sender, "&b/worlds wand &7- get the portal wand (left-click = point 1, right-click = point 2)");
        msg(sender, "&b/worlds portal create <id> <destWorld> [here|x,y,z] &7- portal from your wand selection");
        msg(sender, "&b/worlds portal link <id> <destWorld> [here|x,y,z] &7- link a lit obsidian frame near you");
        msg(sender, "&b/worlds portal delete <id> &7- remove a portal");
        msg(sender, "&b/worlds portal list &7- list portals");
        msg(sender, "&7Your world folders live in &fplugins/Worlds/");
    }

    private void listWorlds(CommandSender sender) {
        List<String> keys = worlds.knownWorlds();
        if (keys.isEmpty()) {
            msg(sender, "&eNo worlds yet.");
            msg(sender, "&7Copy a world folder into &fplugins/Worlds&7, run &b/worlds import&7, or create one with &b/worlds create <name>");
            return;
        }
        msg(sender, "&eWorlds (" + keys.size() + "):");
        for (String key : keys) {
            WorldManager.WorldInfo info = worlds.getInfo(key);
            String status = worlds.isLoaded(key) ? "&a[loaded]" : "&7[not loaded]";
            msg(sender, "&f" + key + " &7(" + info.environment.name().toLowerCase(Locale.ROOT) + ") " + status);
        }
    }

    private void createWorld(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 2) {
            msg(sender, "&cUsage: /worlds create <name> [seed] [normal|nether|end] [flat]");
            return;
        }
        String key = args[1];
        if (!worlds.isValidKey(key)) {
            msg(sender, "&cInvalid world name. Use letters, numbers, dots, _ and - only.");
            return;
        }
        if (worlds.getInfo(key) != null || worlds.folderOf(key).exists()) {
            msg(sender, "&cA world or folder named &f" + key + "&c already exists.");
            return;
        }
        long seed = 0;
        boolean hasSeed = false;
        World.Environment environment = World.Environment.NORMAL;
        WorldType type = null;
        boolean structures = true;
        for (int i = 2; i < args.length; i++) {
            String token = args[i].toLowerCase(Locale.ROOT);
            switch (token) {
                case "normal":
                    environment = World.Environment.NORMAL;
                    break;
                case "nether":
                    environment = World.Environment.NETHER;
                    break;
                case "end":
                case "the_end":
                    environment = World.Environment.THE_END;
                    break;
                case "flat":
                    type = WorldType.FLAT;
                    break;
                case "nostructures":
                case "nostructure":
                case "no-structures":
                    structures = false;
                    break;
                default:
                    try {
                        seed = Long.parseLong(args[i]);
                    } catch (NumberFormatException e) {
                        seed = args[i].hashCode();
                    }
                    hasSeed = true;
                    break;
            }
        }
        World world = worlds.createWorld(key, seed, hasSeed, environment, type, structures);
        if (world == null) {
            msg(sender, "&cCould not create world &f" + key + "&c. Check the server log.");
            return;
        }
        msg(sender, "&aWorld &f" + key + "&a created and loaded.");
        if (sender instanceof Player) {
            ((Player) sender).teleport(world.getSpawnLocation());
        }
    }

    private void importWorlds(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return;
        }
        int before = worlds.knownWorlds().size();
        worlds.scan();
        int after = worlds.knownWorlds().size();
        int added = Math.max(0, after - before);
        msg(sender, "&aScan complete: &f" + after + "&a world(s) found in plugins/Worlds (&f+" + added + "&a new).");
        msg(sender, "&7Run &b/worlds list&7, then &b/worlds load <name>&7.");
    }

    private void loadWorld(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 2) {
            msg(sender, "&cUsage: /worlds load <name>");
            return;
        }
        if (worlds.getInfo(args[1]) == null) {
            msg(sender, "&cUnknown world &f" + args[1] + "&c. Run /worlds import if you just copied its folder in.");
            return;
        }
        World world = worlds.loadWorld(args[1]);
        if (world == null) {
            msg(sender, "&cCould not load &f" + args[1] + "&c. Check the server log.");
            return;
        }
        msg(sender, "&aWorld &f" + args[1] + "&a loaded. Teleport with &b/worlds tp " + args[1]);
    }

    private void unloadWorld(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 2) {
            msg(sender, "&cUsage: /worlds unload <name>");
            return;
        }
        if (worlds.getInfo(args[1]) == null) {
            msg(sender, "&cUnknown world &f" + args[1]);
            return;
        }
        if (!worlds.isLoaded(args[1])) {
            msg(sender, "&eWorld &f" + args[1] + "&e is not loaded.");
            return;
        }
        boolean ok = worlds.unloadWorld(args[1]);
        msg(sender, ok ? "&aWorld &f" + args[1] + "&a unloaded." : "&cCould not unload &f" + args[1] + "&c (players still inside?).");
    }

    private void teleport(CommandSender sender, String[] args) {
        if (args.length < 2) {
            msg(sender, "&cUsage: /worlds tp <name> [player]");
            return;
        }
        String key = args[1];
        if (worlds.getInfo(key) == null) {
            msg(sender, "&cUnknown world &f" + key + "&c. Run /worlds list.");
            return;
        }
        Player target;
        if (args.length >= 3) {
            if (!sender.hasPermission("simpleworlds.admin")) {
                msg(sender, "&cYou don't have permission to teleport other players.");
                return;
            }
            target = Bukkit.getPlayerExact(args[2]);
            if (target == null) {
                msg(sender, "&cPlayer &f" + args[2] + "&c is not online.");
                return;
            }
        } else if (sender instanceof Player) {
            target = (Player) sender;
            if (!target.hasPermission("simpleworlds.tp") && !target.hasPermission("simpleworlds.admin")) {
                msg(sender, "&cYou don't have permission to teleport (simpleworlds.tp).");
                return;
            }
        } else {
            msg(sender, "&cUsage: /worlds tp <name> <player>");
            return;
        }
        World world = worlds.loadWorld(key);
        if (world == null) {
            msg(sender, "&cCould not load &f" + key + "&c. Check the server log.");
            return;
        }
        target.teleport(world.getSpawnLocation());
        msg(target, "&aTeleported to &f" + key + "&a.");
        if (target != sender) {
            msg(sender, "&aTeleported &f" + target.getName() + "&a to &f" + key + "&a.");
        }
    }

    private void deleteWorld(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 2) {
            msg(sender, "&cUsage: /worlds delete <name> confirm");
            return;
        }
        String key = args[1];
        if (worlds.getInfo(key) == null) {
            msg(sender, "&cUnknown world &f" + key);
            return;
        }
        if (args.length < 3 || !"confirm".equalsIgnoreCase(args[2])) {
            msg(sender, "&cDeleting a world folder is permanent. Run exactly:");
            msg(sender, "&f/worlds delete " + key + " confirm");
            return;
        }
        boolean ok = worlds.deleteWorld(key);
        msg(sender, ok ? "&aWorld &f" + key + "&a deleted." : "&cCould not delete &f" + key + "&c (is it still loaded?).");
    }

    private void giveWand(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (!(sender instanceof Player)) {
            msg(sender, "&cOnly players can receive the wand.");
            return;
        }
        Player player = (Player) sender;
        ItemStack wand = PortalManager.createWand();
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(wand);
        for (ItemStack item : leftover.values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), item);
        }
        msg(player, "&aYou received the &bWorlds Wand&a. Left-click a block = point 1, right-click = point 2.");
    }

    private void portalCommand(CommandSender sender, String[] args) {
        if (args.length < 2) {
            msg(sender, "&cUsage: /worlds portal <create|link|delete|list>");
            return;
        }
        switch (args[1].toLowerCase(Locale.ROOT)) {
            case "list":
                listPortals(sender);
                break;
            case "delete":
            case "remove":
                deletePortal(sender, args);
                break;
            case "create":
                createOrLinkPortal(sender, args, true);
                break;
            case "link":
                createOrLinkPortal(sender, args, false);
                break;
            default:
                msg(sender, "&cUsage: /worlds portal <create|link|delete|list>");
                break;
        }
    }

    private void listPortals(CommandSender sender) {
        List<String> ids = portals.portalIds();
        if (ids.isEmpty()) {
            msg(sender, "&eNo portals yet. Try &b/worlds wand&e or build an obsidian frame and use &b/worlds portal link&e.");
            return;
        }
        msg(sender, "&ePortals (" + ids.size() + "):");
        for (String id : ids) {
            PortalManager.Portal portal = portals.getPortal(id);
            msg(sender, "&f" + id + " &7in &f" + portal.worldName + " &7-> &f" + portal.destKey);
        }
    }

    private void deletePortal(CommandSender sender, String[] args) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (args.length < 3) {
            msg(sender, "&cUsage: /worlds portal delete <id>");
            return;
        }
        boolean ok = portals.deletePortal(args[2]);
        msg(sender, ok ? "&aPortal &f" + args[2] + "&a deleted." : "&cNo portal with id &f" + args[2] + "&c. Run /worlds portal list.");
    }

    private void createOrLinkPortal(CommandSender sender, String[] args, boolean useWand) {
        if (!requireAdmin(sender)) {
            return;
        }
        if (!(sender instanceof Player)) {
            msg(sender, "&cOnly a player standing at the portal can create it.");
            return;
        }
        Player player = (Player) sender;
        String verb = useWand ? "create" : "link";
        if (args.length < 4) {
            msg(sender, "&cUsage: /worlds portal " + verb + " <id> <destWorld> [here|x,y,z]");
            return;
        }
        String id = args[2];
        String destKey = args[3];
        if (!PortalManager.isValidId(id)) {
            msg(sender, "&cPortal id may only contain letters, numbers, _ and - (max 32 chars).");
            return;
        }
        if (portals.hasPortal(id)) {
            msg(sender, "&cA portal with id &f" + id + "&c already exists. Delete it first: /worlds portal delete " + id);
            return;
        }
        if (worlds.getInfo(destKey) == null) {
            msg(sender, "&cUnknown destination world &f" + destKey + "&c. Run /worlds list.");
            return;
        }
        World destWorld = worlds.loadWorld(destKey);
        if (destWorld == null) {
            msg(sender, "&cCould not load destination world &f" + destKey + "&c.");
            return;
        }
        String spec = args.length >= 5 ? args[4] : "here";
        Location dest;
        if (spec.equalsIgnoreCase("here")) {
            dest = player.getLocation().clone();
            dest.setWorld(destWorld);
        } else {
            String[] parts = spec.split(",");
            if (parts.length != 3) {
                msg(sender, "&cDestination must be &fhere&c or &fx,y,z&c (example: 100,65,-20).");
                return;
            }
            try {
                dest = new Location(destWorld,
                        Double.parseDouble(parts[0]),
                        Double.parseDouble(parts[1]),
                        Double.parseDouble(parts[2]));
            } catch (NumberFormatException e) {
                msg(sender, "&cThose coordinates are not numbers: &f" + spec);
                return;
            }
        }
        String error = useWand
                ? portals.createFromWand(player, id, destKey, dest)
                : portals.linkExisting(player, id, destKey, dest);
        if (error != null) {
            msg(sender, "&c" + error);
            return;
        }
        msg(sender, "&aPortal &f" + id + "&a created -> &f" + destKey + "&a. Walk into it to teleport!");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        String word = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            for (String sub : Arrays.asList("create", "import", "load", "unload", "tp", "list", "delete", "wand", "portal", "help")) {
                if (sub.startsWith(word)) {
                    out.add(sub);
                }
            }
        } else if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("load") || sub.equals("unload") || sub.equals("tp") || sub.equals("delete") || sub.equals("remove")) {
                for (String key : worlds.knownWorlds()) {
                    if (key.toLowerCase(Locale.ROOT).startsWith(word)) {
                        out.add(key);
                    }
                }
            } else if (sub.equals("portal")) {
                for (String sub2 : Arrays.asList("create", "link", "delete", "remove", "list")) {
                    if (sub2.startsWith(word)) {
                        out.add(sub2);
                    }
                }
            }
        } else if (args.length == 3) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("tp")) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (player.getName().toLowerCase(Locale.ROOT).startsWith(word)) {
                        out.add(player.getName());
                    }
                }
            } else if (sub.equals("delete") && "confirm".startsWith(word)) {
                out.add("confirm");
            } else if (sub.equals("portal")) {
                String portalSub = args[1].toLowerCase(Locale.ROOT);
                if (portalSub.equals("delete") || portalSub.equals("remove")) {
                    for (String id : portals.portalIds()) {
                        if (id.toLowerCase(Locale.ROOT).startsWith(word)) {
                            out.add(id);
                        }
                    }
                }
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("portal")) {
            String portalSub = args[1].toLowerCase(Locale.ROOT);
            if (portalSub.equals("create") || portalSub.equals("link")) {
                for (String key : worlds.knownWorlds()) {
                    if (key.toLowerCase(Locale.ROOT).startsWith(word)) {
                        out.add(key);
                    }
                }
            }
        } else if (args.length == 5 && args[0].equalsIgnoreCase("portal")) {
            if ("here".startsWith(word)) {
                out.add("here");
            }
        }
        return out;
    }
}
