package com.dynacrown.dynacore.paper;

import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.dynacrown.dynacore.core.Core;
import com.dynacrown.dynacore.core.Json;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.plugin.messaging.PluginMessageListener;

/**
 * Dyna's Core as a plugin of a Paper server: it tells {@link Core} what happens on the server and
 * does on the server what Core asks for. Everything worth knowing is in Core.
 */
public final class DynaCorePlugin extends JavaPlugin implements Listener, PluginMessageListener, Core.Wire {
	/** The pack of textures has this name among the packs a server may send: sending it again replaces it. */
	private static final UUID PACK_ID = UUID.nameUUIDFromBytes("dynacore:textures".getBytes(StandardCharsets.UTF_8));

	private final Set<String> in = new HashSet<>(), out = new HashSet<>();
	private Core core;
	private boolean oddHost;

	@Override
	public void onEnable() {
		// Beside the folder "plugins", in the server's own folder: where its owner looks first.
		Path folder = Path.of(Core.FOLDER).toAbsolutePath();
		int format = packFormat();
		core = new Core(folder, this, getClassLoader(), format, getPluginMeta().getVersion());
		core.start();
		getServer().getPluginManager().registerEvents(this, this);
		getServer().getScheduler().runTaskTimer(this, () -> core.tick(), 1L, 1L);
		// A plugin that was loaded while players are on (a reload): they are told to the mods.
		for (Player p : getServer().getOnlinePlayers()) core.joined(p.getUniqueId(), p.getName());
		getLogger().info("Dyna's Core is on. Mods go into " + folder.resolve(Core.MODS) + (format > 0 ? "" : " (the number of this game's resource packs is not known)"));
	}

	@Override
	public void onDisable() {
		if (core != null) core.stop();
		Messenger m = getServer().getMessenger();
		m.unregisterIncomingPluginChannel(this);
		m.unregisterOutgoingPluginChannel(this);
		in.clear();
		out.clear();
	}

	/**
	 * The number this version of the game gives its resource packs, read from the game's own
	 * description of itself; 0 when it is not there.
	 */
	private int packFormat() {
		try (InputStream s = Bukkit.class.getClassLoader().getResourceAsStream("version.json")) {
			if (s == null) return 0;
			Map<String, Object> v = Json.readObject(new String(s.readNBytes(64 * 1024), StandardCharsets.UTF_8));
			Object pack = v.get("pack_version");
			if (pack instanceof Number n) return n.intValue();
			Map<String, Object> p = Json.obj(pack);
			long major = Json.num(p.get("resource_major"), Json.num(p.get("resource"), 0));
			return (int) Math.max(0, Math.min(100_000, major));
		} catch (Exception e) {
			return 0;
		}
	}

	// ---------------------------------------------------------------- what happens on the server

	@EventHandler
	public void joined(PlayerJoinEvent e) {
		core.joined(e.getPlayer().getUniqueId(), e.getPlayer().getName());
	}

	@EventHandler
	public void left(PlayerQuitEvent e) {
		core.left(e.getPlayer().getUniqueId());
	}

	@EventHandler
	public void listens(PlayerRegisterChannelEvent e) {
		core.registered(e.getPlayer().getUniqueId(), e.getChannel());
	}

	@EventHandler
	public void textures(PlayerResourcePackStatusEvent e) {
		if (!PACK_ID.equals(e.getID())) return;
		String what = switch (e.getStatus()) {
			case SUCCESSFULLY_LOADED -> "has the mods' textures now";
			case DECLINED -> "did not want the mods' textures";
			case FAILED_DOWNLOAD -> "could not download the mods' textures (is the textures port open to players?)";
			case INVALID_URL -> "was sent an address for the textures that their game does not take";
			case FAILED_RELOAD -> "downloaded the mods' textures, but their game could not use them";
			default -> null;
		};
		if (what != null) getLogger().info(e.getPlayer().getName() + " " + what);
	}

	@Override
	public void onPluginMessageReceived(String channel, Player player, byte[] message) {
		if (core != null) core.received(player.getUniqueId(), channel, message);
	}

	// ---------------------------------------------------------------- what Core asks for

	@Override
	public void open(String channel, boolean fromPlayers, boolean toPlayers) {
		Messenger m = getServer().getMessenger();
		try {
			if (fromPlayers && in.add(channel)) m.registerIncomingPluginChannel(this, channel, this);
			if (toPlayers && out.add(channel)) m.registerOutgoingPluginChannel(this, channel);
		} catch (RuntimeException e) {
			getLogger().warning("The channel " + channel + " could not be opened: " + e.getMessage());
		}
	}

	@Override
	public boolean send(UUID player, String channel, byte[] data) {
		Player p = getServer().getPlayer(player);
		if (p == null || !out.contains(channel) || !p.getListeningPluginChannels().contains(channel)) return false;
		try {
			p.sendPluginMessage(this, channel, data);
			return true;
		} catch (RuntimeException e) {
			return false;
		}
	}

	@Override
	public boolean listens(UUID player, String channel) {
		Player p = getServer().getPlayer(player);
		return p != null && p.getListeningPluginChannels().contains(channel);
	}

	@Override
	public double distance(UUID a, UUID b) {
		Player one = getServer().getPlayer(a), other = getServer().getPlayer(b);
		if (one == null || other == null || !one.getWorld().equals(other.getWorld())) return -1;
		return one.getLocation().distance(other.getLocation());
	}

	@Override
	public Collection<UUID> players() {
		List<UUID> all = new ArrayList<>();
		for (Player p : getServer().getOnlinePlayers()) all.add(p.getUniqueId());
		return all;
	}

	@Override
	public String name(UUID player) {
		Player p = getServer().getPlayer(player);
		return p == null ? "" : p.getName();
	}

	@Override
	public String address(UUID player) {
		Player p = getServer().getPlayer(player);
		if (p == null) return null;
		// The name the player typed into their game to get here: that is where their game finds this server.
		InetSocketAddress host = p.getVirtualHost();
		String joinedBy = host == null ? null : host.getHostString();
		if (joinedBy != null) {
			// Some versions of the game send more after the name, set off by a sign no name can have.
			for (int i = 0; i < joinedBy.length(); i++) {
				char c = joinedBy.charAt(i);
				if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '.' || c == '-')) {
					String name = joinedBy.substring(0, i);
					if (Core.host(name) != null) return name;
					break;
				}
			}
		}
		if (Core.host(joinedBy) != null) return joinedBy;
		if (joinedBy != null && !joinedBy.isBlank() && !oddHost) {
			oddHost = true;
			getLogger().info("A player's game says it joined by \"" + joinedBy.replaceAll("[^A-Za-z0-9.:\\-\\[\\]_ ]", "?") + "\": that is no address the textures can be fetched from.");
		}
		// Not every server says it. A player on this very computer finds the server there.
		InetSocketAddress from = p.getAddress();
		if (from != null && from.getAddress() != null && from.getAddress().isLoopbackAddress()) return "127.0.0.1";
		// Else the address the server was given in server.properties, if it was given one.
		String ip = getServer().getIp();
		if (ip == null || ip.isBlank()) return null;
		try {
			return java.net.InetAddress.getByName(ip).isAnyLocalAddress() ? null : ip;
		} catch (java.io.IOException | RuntimeException e) {
			return null;
		}
	}

	@Override
	public void offer(UUID player, String url, byte[] hash, String prompt, boolean required) {
		Player p = getServer().getPlayer(player);
		if (p == null) return;
		try {
			p.setResourcePack(PACK_ID, url, hash, prompt, required);
			getLogger().info(p.getName() + " is offered the mods' textures from " + url);
		} catch (RuntimeException e) {
			getLogger().warning("The textures could not be offered to " + p.getName() + ": " + e.getMessage());
		}
	}

	@Override
	public void log(String text) {
		getLogger().info(text);
	}

	@Override
	public void warn(String text) {
		getLogger().warning(text);
	}

	// ---------------------------------------------------------------- the console

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (core == null) return true;
		String what = args.length == 0 ? "status" : args[0].toLowerCase(java.util.Locale.ROOT);
		switch (what) {
			case "status", "mods", "list" -> {
				for (String line : core.status()) sender.sendMessage(line);
			}
			case "reload" -> sender.sendMessage("Dyna's Core: " + core.reload());
			case "textures" -> {
				if (args.length > 1 && args[1].equals("*")) {
					// Everybody, whether their game has the mods or not.
					int asked = 0;
					String why = null;
					for (Player all : getServer().getOnlinePlayers()) {
						String no = core.offer(all.getUniqueId());
						if (no == null) asked++;
						else why = no;
					}
					sender.sendMessage("Dyna's Core: " + asked + " player(s) are asked to download the textures" + (why == null ? "" : "; " + why));
					return true;
				}
				Player p = args.length > 1 ? getServer().getPlayerExact(args[1]) : sender instanceof Player self ? self : null;
				if (p == null) {
					sender.sendMessage("Dyna's Core: say which player: dynacore textures <player>");
				} else {
					String why = core.offer(p.getUniqueId());
					sender.sendMessage("Dyna's Core: " + (why == null ? p.getName() + " is asked to download the textures" : why));
				}
			}
			default -> sender.sendMessage("Dyna's Core: dynacore status | reload | textures <player> | textures *");
		}
		return true;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		if (args.length == 1) {
			List<String> all = new ArrayList<>();
			for (String s : List.of("status", "reload", "textures")) if (s.startsWith(args[0].toLowerCase(java.util.Locale.ROOT))) all.add(s);
			return all;
		}
		return null;
	}
}
