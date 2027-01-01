package com.dynacrown.pocketphone.paper;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.dynacrown.dynacore.api.DynaMod;
import com.dynacrown.dynacore.api.DynaServer;
import com.dynacrown.dynacore.api.DynaText;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.Light;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/**
 * The phones' side of a server that runs plugins (Paper) and not mods. The plugin Dyna's Core
 * finds this class in the mod's jar, in its folder {@code dyna_mod}, and runs it; see
 * {@code dyna.mod.json}. It is what {@code ServerSide} is on a Fabric server: one
 * {@link PhoneServer}, the players' packets passed to it and its answers passed back, and a phone
 * in the hand of everybody whose game has the mod.
 *
 * <p>A Paper server cannot have an item of a mod. The phone is a piece of paper here that is
 * told to look like the phone: the mod in the player's game knows it by that and opens the phone
 * on a right click. The phone's own key (K) opens it without any item.
 *
 * <p>The bank and the shop reach into the players' inventories ({@link PaperPockets}), DynaLock
 * guards chests and doors ({@link PaperLocks}) and the torch lights the world, each done with what
 * a plugin may do on the server.
 */
public final class PaperSide implements DynaMod, Listener {
	private static final String UP = "pocketphone:up", DOWN = "pocketphone:down";
	/** Game ticks between two looks at whether something has to be written down: a minute. */
	private static final int SAVE_EVERY = 1200;
	/** Ticks after a player came in until they are told about the mod, if their game does not have it. */
	private static final int TELL_AFTER = 100;

	private final NamespacedKey mark = new NamespacedKey("pocketphone", "phone");
	private final Map<UUID, Integer> tell = new HashMap<>();
	private DynaServer dyna;
	private PhoneServer phones;
	private PaperLocks locks;
	private Path dir;
	private Plugin plugin;
	private Command command;
	private int tick;

	@Override
	public void start(DynaServer server) {
		dyna = server;
		dir = server.folder();
		locks = new PaperLocks(() -> phones == null ? null : phones.locks, this::isPhone);
		phones = new PhoneServer(this::send, System::currentTimeMillis, this::near, new PaperPockets(this::isPhone), locks);
		try {
			phones.load(dir);
		} catch (Exception e) {
			server.warn("What the phones had stored in " + dir + " could not be read: " + e);
		}
		plugin = Bukkit.getPluginManager().getPlugin("DynaCore");
		if (plugin != null) {
			Bukkit.getPluginManager().registerEvents(this, plugin);
			Bukkit.getPluginManager().registerEvents(locks, plugin);
		}
		// "/phone" hands out another one, for whoever lost theirs.
		command = new Command("phone", "Gives you your Pocket Phone again.", "/phone", new java.util.ArrayList<>()) {
			@Override
			public boolean execute(CommandSender sender, String label, String[] args) {
				if (sender instanceof Player p) give(p, true);
				else sender.sendMessage("Only a player can hold a phone.");
				return true;
			}
		};
		try {
			Bukkit.getCommandMap().register("pocketphone", command);
		} catch (RuntimeException e) {
			server.warn("/phone could not be set up: " + e);
		}
		server.log("The phones' server is up: messages, calls, video, DynaTok, streams, the bank, DynaLock and the torch go through this server.");
	}

	@Override
	public void stop() {
		HandlerList.unregisterAll(this);
		if (locks != null) HandlerList.unregisterAll(locks);
		clearLamps();
		try {
			if (command != null) command.unregister(Bukkit.getCommandMap());
		} catch (RuntimeException e) {
			// The server is going down anyway.
		}
		if (phones != null) save();
		phones = null;
	}

	@Override
	public void tick() {
		if (phones == null) return;
		tick++;
		lamps();
		phones.locks.tick();
		if (tick % 20 == 0) {
			// Who is an admin can change at any time (/op, /deop): looked at once a second.
			for (Player p : Bukkit.getOnlinePlayers()) phones.admin(p.getUniqueId().toString(), p.isOp());
		}
		if (tick % SAVE_EVERY == 0 ? phones.dirty() : tick % 20 == 0 && phones.urgent()) save();
		if (!tell.isEmpty()) {
			for (var it = tell.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Integer> e = it.next();
				if (e.getValue() > tick) continue;
				it.remove();
				Player p = Bukkit.getPlayer(e.getKey());
				if (p != null && !dyna.has(e.getKey())) {
					p.sendMessage("\u00a7bPocket Phone \u00a76" + CREDIT + "\u00a77: this server has phones. Put the Pocket Phone mod into your own game to get one.");
				}
			}
		}
	}

	private static final String CREDIT = "by Dynacrown\uD83D\uDC51";

	private void save() {
		try {
			phones.save(dir);
		} catch (Exception e) {
			dyna.warn("What the phones have stored could not be written to " + dir + ": " + e);
		}
	}

	@Override
	public void joined(UUID player, String name) {
		if (phones == null) return;
		phones.join(player.toString(), name);
		tell.put(player, tick + TELL_AFTER);
	}

	/** The player's game has the mod: they get their phone. */
	@Override
	public void ready(UUID player) {
		tell.remove(player);
		Player p = Bukkit.getPlayer(player);
		if (p != null) give(p, false);
	}

	@Override
	public void left(UUID player) {
		tell.remove(player);
		if (phones != null) phones.leave(player.toString());
	}

	@Override
	public void received(UUID player, String channel, byte[] data) {
		if (phones == null || !UP.equals(channel)) return;
		String json = DynaText.read(data);
		// One phone's bad packet is that phone's problem, not the server's.
		if (json == null || json.length() > Protocol.MAX_C2S_CHARS) return;
		phones.handle(player.toString(), json);
	}

	private void send(String to, String json) {
		if (json.length() > Protocol.MAX_S2C_CHARS) return;
		try {
			// A player without the mod has no phone to tell: Dyna's Core drops it.
			dyna.send(UUID.fromString(to), DOWN, DynaText.write(json));
		} catch (IllegalArgumentException e) {
			// Not a player.
		}
	}

	/** Bluetooth reaches from one player to another in the same world, a few blocks far. */
	private boolean near(String a, String b) {
		try {
			Player one = Bukkit.getPlayer(UUID.fromString(a)), other = Bukkit.getPlayer(UUID.fromString(b));
			return one != null && other != null && one.getWorld().equals(other.getWorld()) && one.getLocation().distance(other.getLocation()) <= Protocol.BT_REACH;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	// ---------------------------------------------------------------- the torch

	/** A light this class put into the world, and whether water stood there. */
	private record Lamp(Block block, boolean water) {
	}

	private final Map<UUID, Lamp> lit = new HashMap<>();

	private static boolean free(Block b) {
		if (b == null || !b.getWorld().isChunkLoaded(b.getX() >> 4, b.getZ() >> 4)) return false;
		if (b.getType().isAir()) return true;
		return b.getType() == Material.WATER && b.getBlockData() instanceof Levelled water && water.getLevel() == 0;
	}

	private static boolean here(Player p, Lamp lamp) {
		Block head = p.getEyeLocation().getBlock();
		if (!lamp.block().equals(head) && !(lamp.block().equals(head.getRelative(BlockFace.DOWN)) && !free(head))) return false;
		return lamp.block().getType() == Material.LIGHT;
	}

	/**
	 * Once a tick: while a player's torch is on, an unseen light stands where their head is and moves
	 * along with them. It is only ever put into air or still water, and only a light that was put
	 * there by this is ever taken away again.
	 */
	private void lamps() {
		if (lit.isEmpty() && !phones.anyLamp()) return;
		for (var it = lit.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Lamp> e = it.next();
			Player p = Bukkit.getPlayer(e.getKey());
			if (p != null && !p.isDead() && phones.lampOn(e.getKey().toString()) && here(p, e.getValue())) continue;
			dark(e.getValue());
			it.remove();
		}
		for (Player p : Bukkit.getOnlinePlayers()) {
			UUID id = p.getUniqueId();
			if (lit.containsKey(id) || p.isDead() || !phones.lampOn(id.toString())) continue;
			try {
				Block at = p.getEyeLocation().getBlock();
				if (!free(at)) at = at.getRelative(BlockFace.DOWN);
				if (!free(at)) continue;
				boolean water = !at.getType().isAir();
				Light light = (Light) Material.LIGHT.createBlockData();
				light.setLevel(Protocol.LAMP_LEVEL);
				light.setWaterlogged(water);
				at.setBlockData(light, false);
				lit.put(id, new Lamp(at, water));
			} catch (RuntimeException e) {
				dyna.warn("A torch could not be lit: " + e);
			}
		}
	}

	private void dark(Lamp lamp) {
		try {
			if (lamp.block().getType() != Material.LIGHT) return;
			lamp.block().setType(lamp.water() ? Material.WATER : Material.AIR, false);
		} catch (RuntimeException e) {
			dyna.warn("A torch's light could not be taken away: " + e);
		}
	}

	private void clearLamps() {
		for (Lamp lamp : lit.values()) dark(lamp);
		lit.clear();
	}

	/** Whoever dies without keeping their things wakes up with a new phone. */
	@EventHandler
	public void respawned(PlayerRespawnEvent e) {
		Player p = e.getPlayer();
		if (plugin == null || dyna == null || !dyna.has(p.getUniqueId())) return;
		Bukkit.getScheduler().runTask(plugin, () -> {
			if (p.isOnline()) give(p, false);
		});
	}

	/** The phone, as a Paper server can have it: paper that is told to look like the mod's phone. */
	private ItemStack phone() {
		ItemStack stack = new ItemStack(Material.PAPER);
		ItemMeta meta = stack.getItemMeta();
		meta.setItemModel(new NamespacedKey("pocketphone", "phone"));
		meta.setItemName("Pocket Phone");
		meta.setMaxStackSize(1);
		meta.setLore(List.of("\u00a77Right click to open", "\u00a76" + CREDIT));
		meta.getPersistentDataContainer().set(mark, PersistentDataType.BYTE, (byte) 1);
		stack.setItemMeta(meta);
		return stack;
	}

	private boolean isPhone(ItemStack stack) {
		if (stack == null || stack.getType() != Material.PAPER || !stack.hasItemMeta()) return false;
		return stack.getItemMeta().getPersistentDataContainer().has(mark, PersistentDataType.BYTE);
	}

	/** Puts a phone into the player's inventory unless there is one already. */
	private void give(Player player, boolean asked) {
		try {
			if (!dyna.has(player.getUniqueId())) {
				if (asked) player.sendMessage("\u00a77The phone is part of the Pocket Phone mod. Put the mod into your own game, then join again.");
				return;
			}
			for (ItemStack stack : player.getInventory().getContents()) {
				if (isPhone(stack)) {
					if (asked) player.sendMessage("You already have your Pocket Phone.");
					return;
				}
			}
			if (player.getInventory().addItem(phone()).isEmpty()) {
				player.sendMessage("\u00a7bPocket Phone \u00a76" + CREDIT + "\u00a77: it is in your inventory. Hold it and right click to open it, or press the phone's key (K).");
			} else {
				player.sendMessage("Your inventory is full. Press the phone's key (K), or make room and type /phone.");
			}
		} catch (RuntimeException e) {
			dyna.warn("A phone could not be handed out: " + e);
		}
	}
}
