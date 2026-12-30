package com.dynacrown.realmlogin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.dynacrown.realmlogin.core.Accounts;
import com.dynacrown.realmlogin.core.Gate;
import com.dynacrown.realmlogin.core.Settings;
import com.dynacrown.realmlogin.core.Wire;


import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dyna Realm sign-in, by Dynacrown.
 *
 * <p>Whoever joins the server stands before a gate until they have given their password: somebody
 * new chooses one, somebody known gives theirs. Until then the server takes nothing from them
 * (see {@link Guard}), nothing hurts them, and they stay where they stand.
 *
 * <p>The mod is needed on the server only. A player's game needs nothing: it is shown the game's
 * own dialog (see {@link Dialogs}), and {@code /register} and {@code /login} work as well. A
 * player who does have the mod gets its own screen, with the picture, instead of the dialog.
 */
public final class RealmLogin implements ModInitializer {
	public static final String MOD_ID = "realmlogin";
	public static final Logger LOGGER = LoggerFactory.getLogger("Dyna Realm sign-in");
	/** Set by the test in the game, which has no server but its own world: ask there as well. */
	public static final String EVERYWHERE = "realmlogin.everywhere";
	/** Set by the test: treat every player as one whose game does not have this mod. */
	public static final String PLAIN = "realmlogin.plain";

	/** What is to be shown to a held player whose game does not have this mod. */
	private static final class Ask {
		/** The server's tick at which the dialog is to be shown; -1 when nothing is due. */
		int showAt = -1;
		/** The tick at which it was last shown; far back when never. */
		int shownAt = -100000;
		/** The player's game has said that it is done loading the world. */
		volatile boolean loaded;
		/** The dialog was shown after that. */
		boolean sinceLoaded;
		/** The player's game tried something a game with the dialog open cannot do: the dialog is gone. */
		volatile boolean nudged;
		/** What was wrong with the last password, for the dialog's red line. */
		String error;
		/** What made the dialog come up the first time; for the test. */
		String how;
	}

	/** Where a held player stands, and stays. */
	private record Spot(ServerLevel level, double x, double y, double z, float yRot, float xRot) {
	}

	/** The gate of the running server; null where nobody is asked (no server, or a world of one's own). */
	private static volatile Gate gate;
	/** Why nobody can be let in: the passwords could not be read. Null when all is well. */
	private static volatile String broken;
	private static final Map<UUID, Spot> SPOTS = new ConcurrentHashMap<>();
	/** The held players whose game has the screen; the others are told what to type. */
	private static final Set<UUID> WITH_SCREEN = ConcurrentHashMap.newKeySet();
	/** The held players whose game does not have it. */
	private static final Map<UUID, Ask> ASKS = new ConcurrentHashMap<>();
	/** False once this version of the game has refused the dialog: then chat tells what to type. */
	private static volatile boolean dialogs = true;
	private static volatile MinecraftServer running;
	/** Passwords are stirred here, one after another, away from the game's own thread. */
	private static final ExecutorService WORK = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Dyna Realm passwords");
		t.setDaemon(true);
		return t;
	});
	private static int ticks;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/** The gate, or null where nobody is asked. */
	public static Gate gate() {
		return gate;
	}

	public static boolean held(UUID id) {
		Gate g = gate;
		return g != null && g.held(id);
	}

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.serverboundPlay().register(LoginPackets.ToServer.TYPE, LoginPackets.ToServer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LoginPackets.ToClient.TYPE, LoginPackets.ToClient.CODEC);

		ServerLifecycleEvents.SERVER_STARTING.register(RealmLogin::starting);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			gate = null;
			broken = null;
			running = null;
			SPOTS.clear();
			WITH_SCREEN.clear();
			ASKS.clear();
		});

		// Held from the very first packet: the connection is made before the player is in the world.
		ServerPlayConnectionEvents.INIT.register((handler, server) -> {
			Gate g = gate;
			ServerPlayer player = handler.player;
			if (g != null && player != null) g.hold(player.getUUID());
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> joined(handler.player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> gone(handler));

		ServerPlayNetworking.registerGlobalReceiver(LoginPackets.ToServer.TYPE, (packet, context) -> {
			ServerPlayer player = context.player();
			MinecraftServer server = context.server();
			String text = packet.text();
			server.execute(() -> fromScreen(server, player, text));
		});

		// Nothing hurts somebody who cannot do anything about it.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && held(player.getUUID())));

		ServerTickEvents.END_SERVER_TICK.register(RealmLogin::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> {
			dispatcher.register(Commands.literal("login").then(Commands.argument("password", Args.rest()).executes(c -> {
				typed(c.getSource(), false, Args.text(c, "password"));
				return 1;
			})));
			dispatcher.register(Commands.literal("register").then(Commands.argument("password twice", Args.rest()).executes(c -> {
				typed(c.getSource(), true, Args.text(c, "password twice"));
				return 1;
			})));
			dispatcher.register(Commands.literal("logout").executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				if (gate == null) c.getSource().sendFailure(Component.literal("Nobody is asked for a password in this world."));
				else again(player);
				return 1;
			}));
			dispatcher.register(Commands.literal("changepassword").then(Commands.argument("old and new", Args.rest()).executes(c -> {
				change(c.getSource(), Args.text(c, "old and new"));
				return 1;
			})));
			// For the owner, from the server's own console: a player who forgot their password chooses a new one.
			// Who may use it is asked when it runs, not by "requires": from 26.4 the game takes only its own
			// kinds of condition there, and those differ from version to version.
			dispatcher.register(Commands.literal("realmlogin")
				.then(Commands.literal("reset").then(Commands.argument("player", Args.word()).executes(c -> {
					if (owner(c.getSource())) reset(c.getSource(), Args.text(c, "player"));
					return 1;
				})))
				.then(Commands.literal("list").executes(c -> {
					if (owner(c.getSource())) list(c.getSource());
					return 1;
				})));
		});
	}

	/** The server's console, and nobody in the game: whoever sits at the console owns the server. */
	private static boolean owner(CommandSourceStack source) {
		if (source.getEntity() == null) return true;
		source.sendFailure(Component.literal("This is typed in the server's console, not in the game."));
		return false;
	}

	// ------------------------------------------------------------------ the server starts

	private static void starting(MinecraftServer server) {
		gate = null;
		broken = null;
		running = server;
		Path dir = FabricLoader.getInstance().getConfigDir().resolve("dynarealm-login");
		Settings settings = Settings.load(dir.resolve("settings.properties"));
		if (!server.isDedicatedServer() && !settings.ownWorlds && !Boolean.getBoolean(EVERYWHERE)) {
			LOGGER.info("This is a world of your own: nobody is asked for a password here. On a server everybody is.");
			return;
		}
		Path file = dir.resolve("passwords.txt");
		Accounts accounts = new Accounts();
		try {
			int bad = accounts.load(file);
			if (bad > 0) {
				// The file is written anew with the next password; what could not be read would be gone. Keep it.
				Path copy = file.resolveSibling("passwords-" + System.currentTimeMillis() + ".damaged.txt");
				Files.copy(file, copy, StandardCopyOption.REPLACE_EXISTING);
				LOGGER.error("{} line(s) of {} could not be read. Those players will be asked to choose a password again. The file as it was is kept as {}", bad, file, copy.getFileName());
			}
		} catch (IOException | RuntimeException e) {
			// Going on with an empty list would let anybody choose a new password for any name. Nobody gets in.
			broken = e.toString();
			LOGGER.error("The passwords in {} could not be read: nobody can sign in until that is put right", file, e);
		}
		gate = new Gate(accounts, settings);
		List<String> missing = missingHooks();
		if (!missing.isEmpty()) {
			LOGGER.error("This version of the game is not one the sign-in knows: it cannot hold players back fully (not found: {})", missing);
		}
		LOGGER.info("{} asks everybody for their password: {} player(s) known; {} seconds, {} tries", settings.serverName, accounts.size(), settings.seconds, settings.tries);
	}

	/** The places in the game where held players' packets are stopped (see the mixins), looked for by name. */
	private static List<String> missingHooks() {
		List<String> missing = new ArrayList<>();
		try {
			Set<String> names = new java.util.HashSet<>();
			for (java.lang.reflect.Method m : net.minecraft.network.protocol.PacketUtils.class.getDeclaredMethods()) names.add("PacketUtils." + m.getName());
			for (java.lang.reflect.Method m : ServerGamePacketListenerImpl.class.getDeclaredMethods()) names.add(m.getName());
			for (java.lang.reflect.Method m : net.minecraft.server.network.ServerCommonPacketListenerImpl.class.getDeclaredMethods()) names.add(m.getName());
			for (String name : new String[] {"PacketUtils.ensureRunningOnSameThread", "handleChat", "handleChatCommand", "handleSignedChatCommand", "handleEditBook", "handleSignUpdate", "handleCustomPayload", "handleCustomClickAction"}) {
				if (!names.contains(name)) missing.add(name);
			}
		} catch (RuntimeException | LinkageError e) {
			missing.add(e.toString());
		}
		return missing;
	}

	// ------------------------------------------------------------------ a player comes and goes

	private static String name(ServerPlayer player) {
		return player.getGameProfile().name();
	}

	private static void joined(ServerPlayer player) {
		Gate g = gate;
		if (g == null || player == null) return;
		if (broken != null) {
			player.connection.disconnect(Component.literal("The sign-in of this server is out of order. Please tell the owner."));
			return;
		}
		hold(g, player, true);
	}

	/** Whether this player's game has the mod, and so its own screen. */
	private static boolean hasScreen(ServerPlayer player) {
		return !Boolean.getBoolean(PLAIN) && ServerPlayNetworking.canSend(player, LoginPackets.ToClient.TYPE);
	}

	/**
	 * Puts a player before the gate where they stand, and tells them what is needed.
	 *
	 * @param joining true when the player's game is still loading the world
	 */
	private static void hold(Gate g, ServerPlayer player, boolean joining) {
		UUID id = player.getUUID();
		Gate.Need need = g.enter(id, name(player), System.currentTimeMillis());
		SPOTS.put(id, new Spot(player.level(), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot()));
		player.closeContainer();
		if (hasScreen(player)) {
			WITH_SCREEN.add(id);
			ASKS.remove(id);
			sendNeed(g, player, need);
			return;
		}
		WITH_SCREEN.remove(id);
		Settings s = g.settings();
		// In chat as well: it is there to read should the dialog be closed, or not be shown at all.
		player.sendSystemMessage(Component.literal(need.register()
			? "Welcome to " + s.serverName + "! You are new here. Choose a password (" + s.minLength + " to " + s.maxLength + " characters): type /register <password> <password>"
			: "Welcome back to " + s.serverName + "! Type /login <password>").withStyle(ChatFormatting.GOLD));
		if (!dialogs) {
			bigWords(player, s, need);
			return;
		}
		// The dialog waits until the player's game has loaded the world (it says so), or five seconds:
		// a game still showing "Loading terrain" has no place for it yet.
		Ask ask = new Ask();
		ask.loaded = !joining;
		ask.showAt = ticks + (joining ? 100 : 2);
		ASKS.put(id, ask);
	}

	/** For a game that takes no dialog: the server's name and what to type, large, in the middle of the screen. */
	private static void bigWords(ServerPlayer player, Settings s, Gate.Need need) {
		player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 200, 20));
		player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(s.serverName).withStyle(ChatFormatting.GOLD)));
		player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(whatToType(need))));
	}

	/** Shows the dialog to a player whose game does not have the mod. */
	private static void showDialog(MinecraftServer server, Gate g, ServerPlayer player, Ask ask) {
		ask.showAt = -1;
		ask.shownAt = ticks;
		ask.nudged = false;
		if (ask.loaded) ask.sinceLoaded = true;
		if (ask.how == null) ask.how = ask.loaded ? "the game had loaded the world" : "five seconds had passed";
		Gate.Need need = g.need(player.getUUID(), System.currentTimeMillis());
		if (need == null || !dialogs) return;
		Settings s = g.settings();
		if (Dialogs.show(server, player, s.serverName, name(player), need.register(), s.minLength, s.maxLength, need.secondsLeft(), ask.error)) return;
		dialogs = false;
		LOGGER.warn("This version of the game shows no sign-in dialog: players without the mod are told to type /register or /login instead");
		bigWords(player, s, need);
	}

	/** Called by the guard, on the network's threads: the player's game has loaded the world. */
	static void loaded(UUID id) {
		Ask ask = ASKS.get(id);
		if (ask != null) ask.loaded = true;
	}

	/** Called by the guard, on the network's threads: the player's game tried something it cannot do with the dialog open. */
	static void nudged(UUID id) {
		Ask ask = ASKS.get(id);
		if (ask != null) ask.nudged = true;
	}

	/** For the test: whether dialogs work in this version, and what the last one said was wrong. */
	public static String dialogState(UUID id) {
		Ask ask = ASKS.get(id);
		return (dialogs ? "dialogs work" : "no dialogs") + (ask == null ? "" : "; shown at tick " + ask.shownAt + " of " + ticks + ", first when " + ask.how + (ask.error == null ? "" : "; said: " + ask.error));
	}

	private static String whatToType(Gate.Need need) {
		return need.register() ? "/register <password> <password>" : "/login <password>";
	}

	private static void sendNeed(Gate g, ServerPlayer player, Gate.Need need) {
		Settings s = g.settings();
		send(player, Wire.join(Wire.NEED, need.register() ? Wire.REGISTER : Wire.LOGIN, s.serverName, name(player), need.secondsLeft(), need.triesLeft(), s.minLength, s.maxLength));
	}

	private static void send(ServerPlayer player, String text) {
		if (hasScreen(player)) ServerPlayNetworking.send(player, new LoginPackets.ToClient(text));
	}

	private static void gone(ServerGamePacketListenerImpl handler) {
		ServerPlayer player = handler.player;
		if (player == null) return;
		UUID id = player.getUUID();
		Gate g = gate;
		if (g != null) g.leave(id);
		SPOTS.remove(id);
		WITH_SCREEN.remove(id);
		ASKS.remove(id);
	}

	/** {@code /logout}: back before the gate, as on joining. */
	private static void again(ServerPlayer player) {
		Gate g = gate;
		if (g == null || broken != null) return;
		g.hold(player.getUUID());
		hold(g, player, false);
	}

	/**
	 * A button of the dialog was pressed. Called by the mixin for everything a dialog sends, on the
	 * network's thread; true when it was this mod's (or a held player's) and the game is not to see it.
	 */
	public static boolean fromDialog(Object listener, ServerboundCustomClickActionPacket packet) {
		if (!(listener instanceof ServerGamePacketListenerImpl game)) return false;
		Gate g = gate;
		MinecraftServer server = running;
		if (g == null || server == null) return false;
		Identifier what = packet.id();
		// Somebody else's dialog: a held player's is dropped like everything else of theirs.
		if (!MOD_ID.equals(what.getNamespace())) return Guard.drops(listener, packet);
		ServerPlayer player = game.player;
		if (player == null) return true;
		String path = what.getPath();
		String password = "", again = "";
		if (packet.payload().orElse(null) instanceof CompoundTag typed) {
			password = typed.getStringOr(Dialogs.PASSWORD, "");
			again = typed.getStringOr(Dialogs.AGAIN, "");
		}
		String first = password, second = again;
		server.execute(() -> pressed(server, player, path, first, second));
		return true;
	}

	private static void pressed(MinecraftServer server, ServerPlayer player, String button, String password, String again) {
		Gate g = gate;
		UUID id = player.getUUID();
		if (g == null || !g.held(id)) {
			// A dialog left over from before: away with it.
			Dialogs.clear(server, player);
			return;
		}
		if (Dialogs.LEAVE.equals(button)) {
			player.connection.disconnect(Component.literal("See you soon!"));
			return;
		}
		if (!Dialogs.SUBMIT.equals(button)) return;
		Gate.Need need = g.need(id, System.currentTimeMillis());
		if (need == null) return;
		// The button has closed the dialog on the player's side. Until the answer is there, a click of
		// theirs is not to bring the old dialog back: the answer brings the new one, or lets them in.
		Ask ask = ASKS.get(id);
		if (ask != null) ask.shownAt = ticks;
		if (need.register() && !password.equals(again)) {
			wrong(player, "The two are not the same. Type it again.");
			return;
		}
		submit(server, player, need.register(), password);
	}

	/** Tells a player without the mod what was wrong: in the dialog, shown anew, and in chat. */
	private static void wrong(ServerPlayer player, String why) {
		player.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.RED));
		Ask ask = ASKS.get(player.getUUID());
		if (ask == null) return;
		ask.error = why;
		ask.showAt = ticks;
	}

	// ------------------------------------------------------------------ a password is given

	private static void fromScreen(MinecraftServer server, ServerPlayer player, String text) {
		Gate g = gate;
		if (g == null || !g.held(player.getUUID())) return;
		String[] p = Wire.split(text);
		switch (p[0]) {
			case Wire.QUIT -> player.connection.disconnect(Component.literal("See you soon!"));
			case Wire.REGISTER, Wire.LOGIN -> submit(server, player, Wire.REGISTER.equals(p[0]), p.length > 1 ? p[1] : "");
			default -> {
			}
		}
	}

	/** {@code /login} and {@code /register}, for players without the screen. */
	private static void typed(CommandSourceStack source, boolean register, String words) {
		ServerPlayer player = source.getPlayer();
		Gate g = gate;
		if (player == null) {
			source.sendFailure(Component.literal("Only a player signs in."));
			return;
		}
		if (g == null) {
			source.sendFailure(Component.literal("Nobody is asked for a password in this world."));
			return;
		}
		if (!g.held(player.getUUID())) {
			source.sendFailure(Component.literal("You are signed in already."));
			return;
		}
		String password = words.trim();
		if (register) {
			String[] two = password.split("\\s+");
			if (two.length != 2) {
				source.sendFailure(Component.literal("Type the password twice, without spaces in it: /register <password> <password>"));
				return;
			}
			if (!two[0].equals(two[1])) {
				source.sendFailure(Component.literal("The two are not the same. Type it again."));
				return;
			}
			password = two[0];
		}
		submit(source.getServer(), player, register, password);
	}

	private static void submit(MinecraftServer server, ServerPlayer player, boolean register, String password) {
		Gate g = gate;
		if (g == null) return;
		UUID id = player.getUUID();
		WORK.execute(() -> {
			Gate.Outcome outcome;
			try {
				outcome = g.submit(id, register, password, System.currentTimeMillis());
			} catch (RuntimeException e) {
				LOGGER.error("A password could not be looked at", e);
				return;
			}
			server.execute(() -> answer(server, g, id, outcome));
		});
	}

	private static void answer(MinecraftServer server, Gate g, UUID id, Gate.Outcome outcome) {
		ServerPlayer player = server.getPlayerList().getPlayer(id);
		if (player == null || g != gate) return;
		switch (outcome.kind()) {
			case REGISTERED, SIGNED_IN -> {
				boolean fresh = outcome.kind() == Gate.Kind.REGISTERED;
				// Their own game may have let them fall or drift meanwhile: back to where the server kept them.
				Spot spot = SPOTS.remove(id);
				if (spot != null) put(player, spot);
				send(player, Wire.join(Wire.OK, fresh ? Wire.REGISTER : Wire.LOGIN));
				// A game without the mod may have the dialog up (signing in by /login leaves it there): away with it.
				// (Asked of WITH_SCREEN, not of ASKS: the tick may have cleared that already, the player being in.)
				boolean plain = !WITH_SCREEN.remove(id);
				ASKS.remove(id);
				if (plain && dialogs) Dialogs.clear(server, player);
				String realm = g.settings().serverName;
				player.sendSystemMessage(Component.literal(fresh ? "Your password is kept. Welcome to " + realm + "!" : "Welcome back to " + realm + "!").withStyle(ChatFormatting.GOLD), true);
				if (fresh) player.sendSystemMessage(Component.literal("You will be asked for your password each time you join. /changepassword <old> <new> changes it.").withStyle(ChatFormatting.GRAY));
				LOGGER.info("{} {}", name(player), fresh ? "chose a password and is in" : "signed in");
			}
			case ERROR -> {
				if (WITH_SCREEN.contains(id)) send(player, Wire.join(Wire.ERROR, outcome.text(), outcome.triesLeft()));
				else wrong(player, outcome.text());
			}
			case KICK -> {
				LOGGER.info("{} was sent away: {}", name(player), outcome.text());
				player.connection.disconnect(Component.literal(outcome.text()));
			}
			case NONE -> {
			}
		}
	}

	private static void put(ServerPlayer player, Spot spot) {
		if (player.level() == spot.level()) player.connection.teleport(spot.x(), spot.y(), spot.z(), spot.yRot(), spot.xRot());
		else player.teleportTo(spot.level(), spot.x(), spot.y(), spot.z(), Set.of(), spot.yRot(), spot.xRot(), true);
	}

	private static void change(CommandSourceStack source, String words) {
		ServerPlayer player = source.getPlayer();
		Gate g = gate;
		if (player == null || g == null) {
			source.sendFailure(Component.literal("There is no password to change here."));
			return;
		}
		String[] two = words.trim().split("\\s+");
		if (two.length != 2) {
			source.sendFailure(Component.literal("Type: /changepassword <old> <new>"));
			return;
		}
		UUID id = player.getUUID();
		String name = name(player);
		MinecraftServer server = source.getServer();
		WORK.execute(() -> {
			String why;
			try {
				why = g.change(id, name, two[0], two[1], System.currentTimeMillis());
			} catch (RuntimeException e) {
				why = "The server could not do that. Try again.";
			}
			String said = why;
			server.execute(() -> {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p == null) return;
				if (said == null) p.sendSystemMessage(Component.literal("Your password is changed.").withStyle(ChatFormatting.GREEN));
				else p.sendSystemMessage(Component.literal(said).withStyle(ChatFormatting.RED));
			});
		});
	}

	private static void reset(CommandSourceStack source, String who) {
		Gate g = gate;
		if (g == null) {
			source.sendFailure(Component.literal("Nobody is asked for a password in this world."));
			return;
		}
		Accounts.Entry entry = g.accounts().byName(who);
		if (entry == null) {
			source.sendFailure(Component.literal("No player called " + who + " has a password here."));
			return;
		}
		g.accounts().remove(entry.id());
		ServerPlayer online = source.getServer().getPlayerList().getPlayer(entry.id());
		if (online != null) online.connection.disconnect(Component.literal("Your password was reset. Join again and choose a new one."));
		source.sendSystemMessage(Component.literal(entry.name() + " will choose a new password when they next join."));
	}

	private static void list(CommandSourceStack source) {
		Gate g = gate;
		if (g == null) {
			source.sendFailure(Component.literal("Nobody is asked for a password in this world."));
			return;
		}
		StringBuilder names = new StringBuilder();
		for (Accounts.Entry e : g.accounts().all()) names.append(names.length() == 0 ? "" : ", ").append(e.name());
		source.sendSystemMessage(Component.literal(g.accounts().size() + " player(s) have a password: " + names));
	}

	// ------------------------------------------------------------------ every tick

	private static void tick(MinecraftServer server) {
		Gate g = gate;
		ticks++;
		if (g == null || g.waiting() == 0) return;
		long now = System.currentTimeMillis();
		for (Map.Entry<UUID, Ask> e : ASKS.entrySet()) {
			Ask ask = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !g.held(e.getKey())) {
				ASKS.remove(e.getKey());
				continue;
			}
			// Due; or the game has only now loaded the world; or the dialog is gone from the player's
			// screen (they could click or type in chat). Not twice within two seconds: a click made
			// just before the dialog arrived is still on its way.
			boolean settled = ticks - ask.shownAt >= 40;
			if (!settled) ask.nudged = false;
			boolean due = ask.showAt >= 0 && (ticks >= ask.showAt || ask.loaded);
			boolean lost = settled && (ask.nudged || (ask.loaded && !ask.sinceLoaded));
			if (due || lost) showDialog(server, g, player, ask);
		}
		if (ticks % 20 != 0) return;
		for (UUID id : g.late(now)) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				// Nobody of that name is here any more.
				g.leave(id);
				continue;
			}
			LOGGER.info("{} took too long to sign in", name(player));
			player.connection.disconnect(Component.literal("You took too long to sign in. Join again when you are ready."));
		}
		boolean remind = ticks % 100 == 0;
		for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
			UUID id = player.getUUID();
			if (!g.held(id)) continue;
			// The server does not move them; should the world have (water, a piston, a cart), back they go.
			Spot spot = SPOTS.get(id);
			if (spot != null && (player.level() != spot.level() || Math.abs(player.getX() - spot.x()) + Math.abs(player.getY() - spot.y()) + Math.abs(player.getZ() - spot.z()) > 0.2)) put(player, spot);
			if (!remind) continue;
			Gate.Need need = g.need(id, now);
			if (need == null) continue;
			// Said again every few seconds: a screen that got lost comes back, and the time left stays true.
			if (WITH_SCREEN.contains(id)) sendNeed(g, player, need);
			else if (!dialogs) player.sendSystemMessage(Component.literal(whatToType(need) + "   (" + need.secondsLeft() + " s)").withStyle(ChatFormatting.GOLD), true);
		}
	}
}
