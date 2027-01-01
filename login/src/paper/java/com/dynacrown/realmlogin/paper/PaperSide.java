package com.dynacrown.realmlogin.paper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

import com.dynacrown.dynacore.api.DynaMod;
import com.dynacrown.dynacore.api.DynaServer;
import com.dynacrown.dynacore.api.DynaText;
import com.dynacrown.realmlogin.core.Door;

import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.event.player.PlayerClientLoadedWorldEvent;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.player.PlayerBucketFillEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.plugin.Plugin;

/**
 * The sign-in on a Paper server. The plugin Dyna's Core finds this class in the mod's jar (it is
 * named in {@code dyna.mod.json}) and runs it; nothing of Fabric is used here.
 *
 * <p>Who is asked what, and when, is decided by {@link Door}; this class does on the server what
 * the door wants done, and keeps a player who has not signed in from doing anything: they stand
 * where they joined, nothing hurts them, and whatever they try is undone before the server acts
 * on it. Only {@code /login} and {@code /register} get through, and the sign-in itself.
 */
public final class PaperSide implements DynaMod, Listener, Door.Host {
	private static final String UP = "realmlogin:up", DOWN = "realmlogin:down";

	private final Map<UUID, Location> spots = new ConcurrentHashMap<>();
	private final List<Command> commands = new ArrayList<>();
	private DynaServer dyna;
	private Plugin plugin;
	private Door door;
	private PaperDialogs dialogs;
	private LogHush hush;
	private ExecutorService work;
	/** False once Dyna's Core turned out to be too old to keep the other mods from hearing a held player. */
	private boolean canHold = true;

	// ------------------------------------------------------------------ Dyna's Core calls these

	@Override
	public void start(DynaServer server) {
		dyna = server;
		plugin = Bukkit.getPluginManager().getPlugin("DynaCore");
		if (plugin == null) throw new IllegalStateException("the plugin Dyna's Core is not there");
		// Passwords are stirred here, one after another, away from the server's own thread.
		work = Executors.newSingleThreadExecutor(r -> {
			Thread t = new Thread(r, "Dyna Realm passwords");
			t.setDaemon(true);
			return t;
		});
		door = new Door(this, System::currentTimeMillis);
		door.start(server.folder());
		Bukkit.getPluginManager().registerEvents(this, plugin);
		try {
			dialogs = new PaperDialogs(plugin, (player, button, password, again) -> {
				Door d = door;
				if (d != null) d.pressed(player, button, password, again);
			});
			Bukkit.getPluginManager().registerEvents(dialogs, plugin);
		} catch (RuntimeException | LinkageError e) {
			dialogs = null;
			server.warn("This server has no dialogs (" + e + "): players without the mod are told to type /register or /login instead");
		}
		try {
			hush = LogHush.put();
		} catch (RuntimeException | LinkageError e) {
			hush = null;
			server.warn("Passwords typed as /login or /register cannot be kept out of this server's log (" + e + "). The dialog and the mod's screen do not write them there.");
		}
		command("login", "Signs you in.", "/login <password>", (sender, words) -> typed(sender, false, words));
		command("register", "Chooses your password.", "/register <password> <password>", (sender, words) -> typed(sender, true, words));
		command("logout", "Puts you back before the sign-in.", "/logout", (sender, words) -> {
			if (!(sender instanceof Player p)) sender.sendMessage("Only a player signs out.");
			else tell(sender, door.logout(p.getUniqueId(), p.getName()));
		});
		command("changepassword", "Changes your password.", "/changepassword <old> <new>", (sender, words) -> {
			if (!(sender instanceof Player p)) sender.sendMessage("Only a player has a password.");
			else tell(sender, door.change(p.getUniqueId(), p.getName(), words));
		});
		// For the owner, from the server's own console: a player who forgot their password chooses a new one.
		command("realmlogin", "The sign-in, for the server's owner.", "realmlogin status | list | reset <player>", (sender, words) -> {
			if (!(sender instanceof ConsoleCommandSender)) {
				sender.sendMessage(Component.text("This is typed in the server's console, not in the game.", NamedTextColor.RED));
				return;
			}
			String[] w = words.trim().split("\\s+");
			if (w[0].equals("list")) sender.sendMessage(door.list());
			else if (w[0].equals("reset") && w.length == 2) sender.sendMessage(door.reset(w[1]));
			else if (w[0].equals("status") || w[0].isEmpty()) for (String line : door.status()) sender.sendMessage(line);
			else sender.sendMessage("realmlogin status | list | reset <player>");
		});
	}

	@Override
	public void stop() {
		HandlerList.unregisterAll(this);
		if (dialogs != null) HandlerList.unregisterAll(dialogs);
		for (Command c : commands) {
			try {
				c.unregister(Bukkit.getCommandMap());
			} catch (RuntimeException e) {
				// The server is going down anyway.
			}
		}
		commands.clear();
		if (door != null) door.stop();
		door = null;
		if (work != null) work.shutdownNow();
		if (hush != null) {
			try {
				hush.take();
			} catch (RuntimeException | LinkageError e) {
				// It stays where it is, and goes with the server.
			}
		}
		hush = null;
		spots.clear();
	}

	@Override
	public void tick() {
		if (door != null) door.tick();
	}

	@Override
	public void joined(UUID player, String name) {
		if (door != null) door.joined(player, name);
	}

	@Override
	public void ready(UUID player) {
		if (door != null) door.ready(player);
	}

	@Override
	public void left(UUID player) {
		if (door != null) door.left(player);
	}

	@Override
	public void received(UUID player, String channel, byte[] data) {
		if (door == null || !UP.equals(channel)) return;
		String text = DynaText.read(data);
		if (text != null) door.fromScreen(player, text);
	}

	// ------------------------------------------------------------------ the commands

	private interface Typed {
		void run(CommandSender sender, String words);
	}

	private void command(String name, String about, String usage, Typed typed) {
		Command command = new Command(name, about, usage, new ArrayList<>()) {
			@Override
			public boolean execute(CommandSender sender, String label, String[] args) {
				if (door == null) sender.sendMessage("The sign-in is not running.");
				else typed.run(sender, String.join(" ", args));
				return true;
			}

			@Override
			public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
				// Nothing is offered where a password is typed.
				return new ArrayList<>();
			}
		};
		try {
			Bukkit.getCommandMap().register("realmlogin", command);
			commands.add(command);
		} catch (RuntimeException e) {
			dyna.warn("/" + name + " could not be set up: " + e);
		}
	}

	private static void tell(CommandSender sender, String why) {
		if (why != null) sender.sendMessage(Component.text(why, NamedTextColor.RED));
	}

	private void typed(CommandSender sender, boolean register, String words) {
		if (!(sender instanceof Player p)) {
			sender.sendMessage("Only a player signs in.");
			return;
		}
		tell(sender, door.typed(p.getUniqueId(), register, words));
	}

	// ------------------------------------------------------------------ what the door asks of the server

	@Override
	public boolean online(UUID player) {
		Player p = Bukkit.getPlayer(player);
		return p != null && p.isOnline();
	}

	@Override
	public boolean hasScreen(UUID player) {
		return dyna.has(player);
	}

	@Override
	public void toScreen(UUID player, String text) {
		dyna.send(player, DOWN, DynaText.write(text));
	}

	@Override
	public boolean dialog(UUID player, String realm, String name, boolean register, int shortest, int longest, int secondsLeft, String error) {
		Player p = Bukkit.getPlayer(player);
		if (dialogs == null) return false;
		// Nobody there to show it to: that says nothing about the server.
		if (p == null) return true;
		return dialogs.show(p, realm, name, register, shortest, longest, secondsLeft, error);
	}

	@Override
	public void closeDialog(UUID player) {
		Player p = Bukkit.getPlayer(player);
		if (p != null && dialogs != null) dialogs.close(p);
	}

	private static NamedTextColor colour(Door.Tone tone) {
		return switch (tone) {
			case GOLD -> NamedTextColor.GOLD;
			case RED -> NamedTextColor.RED;
			case GREEN -> NamedTextColor.GREEN;
			case GREY -> NamedTextColor.GRAY;
		};
	}

	@Override
	public void say(UUID player, String text, Door.Tone tone) {
		Player p = Bukkit.getPlayer(player);
		if (p != null) p.sendMessage(Component.text(text, colour(tone)));
	}

	@Override
	public void bar(UUID player, String text) {
		Player p = Bukkit.getPlayer(player);
		if (p != null) p.sendActionBar(Component.text(text, NamedTextColor.GOLD));
	}

	@Override
	public void title(UUID player, String title, String below) {
		Player p = Bukkit.getPlayer(player);
		if (p == null) return;
		p.showTitle(Title.title(Component.text(title, NamedTextColor.GOLD), Component.text(below),
				Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(10), Duration.ofSeconds(1))));
	}

	@Override
	public void kick(UUID player, String why) {
		Player p = Bukkit.getPlayer(player);
		if (p != null) p.kick(Component.text(why));
	}

	@Override
	public void keep(UUID player) {
		Player p = Bukkit.getPlayer(player);
		if (p == null) return;
		spots.put(player, p.getLocation().clone());
		p.closeInventory();
	}

	@Override
	public void back(UUID player) {
		Player p = Bukkit.getPlayer(player);
		Location spot = spots.get(player);
		if (p == null || spot == null) return;
		Location now = p.getLocation();
		boolean elsewhere = now.getWorld() != spot.getWorld() || Math.abs(now.getX() - spot.getX()) + Math.abs(now.getY() - spot.getY()) + Math.abs(now.getZ() - spot.getZ()) > 0.2;
		if (!elsewhere) return;
		// Where they stood, looking where they look now.
		Location to = spot.clone();
		to.setYaw(now.getYaw());
		to.setPitch(now.getPitch());
		p.teleport(to);
	}

	@Override
	public void release(UUID player) {
		spots.remove(player);
	}

	@Override
	public void hold(UUID player, boolean held) {
		if (!canHold) return;
		try {
			dyna.hold(player, held);
		} catch (LinkageError e) {
			canHold = false;
			dyna.warn("This Dyna's Core is older than 1.1.0: it cannot keep the other mods from hearing a player who has not signed in. Put the newer DynaCore jar into the plugins folder.");
		}
	}

	@Override
	public void work(Runnable slow) {
		try {
			work.execute(slow);
		} catch (RejectedExecutionException e) {
			// The server is stopping.
		}
	}

	@Override
	public void soon(Runnable task) {
		try {
			Bukkit.getScheduler().runTask(plugin, task);
		} catch (RuntimeException e) {
			// The server is stopping.
		}
	}

	@Override
	public void log(String text) {
		dyna.log(text);
	}

	@Override
	public void warn(String text) {
		dyna.warn(text);
	}

	// ------------------------------------------------------------------ a held player does nothing

	private boolean held(Entity entity) {
		Door d = door;
		return d != null && entity instanceof Player p && d.held(p.getUniqueId());
	}

	/** Undoes what a held player tried. */
	private void stop(Cancellable e, Entity who) {
		if (held(who)) e.setCancelled(true);
	}

	/** The same, for what a game cannot do while the dialog is open: if it did, the dialog is gone, and is shown again. */
	private void stopByHand(Cancellable e, Entity who) {
		if (!held(who)) return;
		e.setCancelled(true);
		door.nudged(who.getUniqueId());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void moved(PlayerMoveEvent e) {
		// Looking around is theirs; going anywhere is not.
		if (e.hasChangedPosition()) stop(e, e.getPlayer());
	}

	@EventHandler
	public void loadedWorld(PlayerClientLoadedWorldEvent e) {
		Door d = door;
		if (d != null) d.loaded(e.getPlayer().getUniqueId());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void chat(AsyncChatEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void typedCommand(PlayerCommandPreprocessEvent e) {
		if (!held(e.getPlayer()) || Door.signsIn(e.getMessage())) return;
		e.setCancelled(true);
		door.nudged(e.getPlayer().getUniqueId());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void hurt(EntityDamageEvent e) {
		// Nothing hurts somebody who cannot do anything about it; and they hurt nobody.
		stop(e, e.getEntity());
		if (e instanceof EntityDamageByEntityEvent by) stopByHand(e, by.getDamager());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void hungry(FoodLevelChangeEvent e) {
		stop(e, e.getEntity());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void hunted(EntityTargetEvent e) {
		if (e.getTarget() != null) stop(e, e.getTarget());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void opened(InventoryOpenEvent e) {
		stop(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void clicked(InventoryClickEvent e) {
		stopByHand(e, e.getWhoClicked());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void dragged(InventoryDragEvent e) {
		stopByHand(e, e.getWhoClicked());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void dropped(PlayerDropItemEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void swapped(PlayerSwapHandItemsEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void chose(PlayerItemHeldEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void used(PlayerInteractEvent e) {
		// Standing on a plate is no click: it says nothing about the dialog.
		if (e.getAction() == Action.PHYSICAL) stop(e, e.getPlayer());
		else stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void usedOn(PlayerInteractEntityEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void swung(PlayerAnimationEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void broke(BlockBreakEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void placed(BlockPlaceEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void poured(PlayerBucketEmptyEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void filled(PlayerBucketFillEvent e) {
		stopByHand(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void pickedUp(EntityPickupItemEvent e) {
		stop(e, e.getEntity());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void ate(PlayerItemConsumeEvent e) {
		stop(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void wroteBook(PlayerEditBookEvent e) {
		stop(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void wroteSign(SignChangeEvent e) {
		stop(e, e.getPlayer());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void rode(VehicleEnterEvent e) {
		stop(e, e.getEntered());
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void portal(PlayerPortalEvent e) {
		stop(e, e.getPlayer());
	}
}
