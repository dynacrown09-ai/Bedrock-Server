package com.dynacrown.pocketphone;

import java.nio.file.Path;
import java.util.UUID;

import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;

import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;

/**
 * The world's side of the phones: one {@link PhoneServer} for each running world. It gives
 * every player a phone, passes packets between the game and the phone server, and keeps what the
 * phone server knows in the world's own folder.
 */
final class ServerSide {
	/** Game ticks between two looks at whether something has to be written down: a minute. */
	private static final int SAVE_EVERY = 1200;

	private static MinecraftServer server;
	private static PhoneServer phones;
	private static Path dir;

	private ServerSide() {
	}

	static void start() {
		ServerLifecycleEvents.SERVER_STARTED.register(ServerSide::started);
		ServerLifecycleEvents.SERVER_STOPPING.register(s -> stopping());
		ServerTickEvents.END_SERVER_TICK.register(s -> {
			if (phones == null) return;
			Lamps.tick(s, phones);
			try {
				phones.locks.tick();
			} catch (RuntimeException e) {
				PocketPhone.LOGGER.warn("The locks could not be looked after: {}", e.toString());
			}
			// Who is an admin can change at any time (/op, /deop): looked at once a second.
			if (s.getTickCount() % 20 == 0) admins(s);
			// The bank's books are written within a second of a change: money and the things in the shop are nowhere else.
			if (s.getTickCount() % SAVE_EVERY == 0 ? phones.dirty() : s.getTickCount() % 20 == 0 && phones.urgent()) save();
		});
		McLocks.start(() -> phones == null ? null : phones.locks, () -> server);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, s) -> joined(handler.player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, s) -> {
			if (phones == null) return;
			try {
				phones.leave(id(handler.player));
			} catch (RuntimeException e) {
				PocketPhone.LOGGER.error("A phone could not be signed off", e);
			}
		});
		// Whoever dies without keeping their things wakes up with a new phone.
		ServerPlayerEvents.AFTER_RESPAWN.register((before, now, alive) -> give(now, false));
		ServerPlayNetworking.registerGlobalReceiver(PhonePackets.ToServer.TYPE, (packet, context) -> {
			if (phones == null) return;
			try {
				phones.handle(id(context.player()), packet.json());
			} catch (RuntimeException e) {
				// One phone's bad packet is that phone's problem, not the server's.
				PocketPhone.LOGGER.warn("A phone packet could not be handled: {}", e.toString());
			}
		});
	}

	private static java.lang.reflect.Method isOp, isOwner, nameAndId;
	private static boolean adminsLooked;
	private static String adminsHow = "not looked yet";

	/**
	 * Tells the phones who the world's admins are: the operators of a server, and the owner of a
	 * single player world. The game has renamed what it asks this with between versions, so it is
	 * looked up by name; where nothing fits, nobody is an admin and the log says so once.
	 */
	private static void admins(MinecraftServer s) {
		try {
			Object list = s.getPlayerList();
			if (!adminsLooked) {
				adminsLooked = true;
				for (java.lang.reflect.Method m : list.getClass().getMethods()) {
					if (m.getName().equals("isOp") && m.getParameterCount() == 1 && m.getReturnType() == boolean.class) isOp = m;
				}
				for (java.lang.reflect.Method m : s.getClass().getMethods()) {
					if (m.getName().equals("isSingleplayerOwner") && m.getParameterCount() == 1 && m.getReturnType() == boolean.class) isOwner = m;
				}
				for (java.lang.reflect.Method m : ServerPlayer.class.getMethods()) {
					if (m.getName().equals("nameAndId") && m.getParameterCount() == 0) nameAndId = m;
				}
				adminsHow = "operators: " + (isOp == null ? "not found" : "isOp(" + isOp.getParameterTypes()[0].getSimpleName() + ")")
						+ ", owner: " + (isOwner == null ? "not found" : "isSingleplayerOwner(" + isOwner.getParameterTypes()[0].getSimpleName() + ")");
				if (isOp == null && isOwner == null) PocketPhone.LOGGER.warn("This version of the game does not say who its operators are: nobody films a minute");
			}
			for (ServerPlayer player : s.getPlayerList().getPlayers()) {
				phones.admin(id(player), asks(isOp, list, player) || asks(isOwner, s, player));
			}
		} catch (RuntimeException | LinkageError e) {
			adminsHow = "failed: " + e;
		}
	}

	/** Asks {@code on} about a player with whatever this version of the game wants to be asked with. */
	private static boolean asks(java.lang.reflect.Method m, Object on, ServerPlayer player) {
		if (m == null) return false;
		try {
			Class<?> wants = m.getParameterTypes()[0];
			Object who = player.getGameProfile();
			if (!wants.isInstance(who) && nameAndId != null) who = nameAndId.invoke(player);
			return wants.isInstance(who) && Boolean.TRUE.equals(m.invoke(on, who));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** For the test in the game: how the admins are found, and whether this player is one. */
	static String adminState(UUID player) {
		PhoneServer p = phones;
		return adminsHow + "; " + (p != null && p.admin(player.toString()) ? "admin" : "no admin");
	}

	/** For the test in the game: how many locks and how many streams the server has; -1 and -1 when no world runs. */
	static int[] counts() {
		PhoneServer p = phones;
		return p == null ? new int[] {-1, -1} : new int[] {p.locks.count(), p.lives.count()};
	}

	private static String id(ServerPlayer player) {
		return player.getUUID().toString();
	}

	private static ServerPlayer player(String id) {
		if (server == null) return null;
		try {
			return server.getPlayerList().getPlayer(UUID.fromString(id));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static void started(MinecraftServer s) {
		server = s;
		dir = s.getWorldPath(LevelResource.ROOT).resolve("pocketphone");
		phones = new PhoneServer(ServerSide::send, System::currentTimeMillis, ServerSide::near, new McPockets(ServerSide::player), McLocks.doors(ServerSide::player));
		com.dynacrown.pocketphone.core.Doorway.open(phones);
		try {
			phones.load(dir);
		} catch (Exception e) {
			PocketPhone.LOGGER.error("What the phones had stored in {} could not be read", dir, e);
		}
		// A lock that holds less than it says is worse than none: say so, once, where the owner of the server looks.
		try {
			String missing = McLocks.missingGuards();
			if (missing.isEmpty()) {
				PocketPhone.LOGGER.info("DynaLock: all guards are in place (mobs, redstone, hoppers, explosions, pistons)");
			} else {
				PocketPhone.LOGGER.warn("DynaLock: these guards could not be put in place, so locked blocks are NOT safe from: {}. "
						+ "Another mod or this version of the game keeps them out; please report it with the list of your mods.", missing);
			}
		} catch (RuntimeException | LinkageError e) {
			PocketPhone.LOGGER.warn("DynaLock: could not check its guards: {}", e.toString());
		}
	}

	private static void stopping() {
		// No light of a torch stays behind in the saved world.
		Lamps.clear();
		McLocks.stop();
		if (phones != null) save();
		com.dynacrown.pocketphone.core.Doorway.open(null);
		phones = null;
		server = null;
	}

	private static void save() {
		try {
			phones.save(dir);
		} catch (Exception e) {
			PocketPhone.LOGGER.error("What the phones have stored could not be written to {}", dir, e);
		}
	}

	private static void send(String to, String json) {
		ServerPlayer player = player(to);
		if (player == null || json.length() > Protocol.MAX_S2C_CHARS) return;
		// A player without the mod has no phone to tell.
		if (!ServerPlayNetworking.canSend(player, PhonePackets.ToClient.TYPE)) return;
		ServerPlayNetworking.send(player, new PhonePackets.ToClient(json));
	}

	/** Bluetooth reaches from one player to another in the same world, a few blocks far. */
	private static boolean near(String a, String b) {
		ServerPlayer one = player(a), other = player(b);
		return one != null && other != null && one.level() == other.level() && one.distanceTo(other) <= Protocol.BT_REACH;
	}

	private static void joined(ServerPlayer player) {
		give(player, false);
		if (phones == null) return;
		try {
			phones.join(id(player), player.getGameProfile().name());
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.error("A phone could not be signed on", e);
		}
	}

	/** Puts a phone into the player's inventory unless there is one already. */
	static void give(ServerPlayer player, boolean asked) {
		try {
			Inventory inventory = player.getInventory();
			if (inventory.contains(stack -> stack.getItem() == PocketPhone.PHONE)) {
				if (asked) player.sendSystemMessage(Component.literal("You already have your Pocket Phone."));
				return;
			}
			if (inventory.add(new ItemStack(PocketPhone.PHONE))) {
				player.sendSystemMessage(Component.literal("Pocket Phone ").withStyle(ChatFormatting.AQUA)
						.append(Component.literal(PocketPhone.CREDIT).withStyle(ChatFormatting.GOLD))
						.append(Component.literal(": it is in your inventory. Hold it and right click to open it.").withStyle(ChatFormatting.GRAY)));
			} else {
				player.sendSystemMessage(Component.literal("Your inventory is full. Make room and type /phone to get your Pocket Phone."));
			}
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.error("A phone could not be handed out", e);
		}
	}
}
