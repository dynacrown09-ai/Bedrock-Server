package com.dynacrown.dynalaptop;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.core.Gear;
import com.dynacrown.dynalaptop.core.PhoneLink;
import com.dynacrown.dynalaptop.core.Place;
import com.dynacrown.dynalaptop.core.Routers;
import com.dynacrown.dynalaptop.core.Wire;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.MessageArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dyna Laptop: a laptop to put down, and DynaOS on its screen. This class is the server's side in
 * the game: it registers the block, carries the lines between the screens and the desks
 * ({@link Desks}, which knows nothing of the game), and watches that nobody stays at a laptop that
 * is gone.
 */
public final class DynaLaptop implements ModInitializer {
	public static final String MOD_ID = "dynalaptop";
	public static final Logger LOGGER = LoggerFactory.getLogger("Dyna Laptop");

	public static final ResourceKey<Block> BLOCK_KEY = ResourceKey.create(Registries.BLOCK, id("laptop"));
	public static final ResourceKey<Item> ITEM_KEY = ResourceKey.create(Registries.ITEM, id("laptop"));
	public static Block LAPTOP;
	public static Item LAPTOP_ITEM;
	public static final ResourceKey<Block> ROUTER_KEY = ResourceKey.create(Registries.BLOCK, id("router"));
	public static final ResourceKey<Item> ROUTER_ITEM_KEY = ResourceKey.create(Registries.ITEM, id("router"));
	public static Block ROUTER;
	public static Item ROUTER_ITEM;
	/** The things that stand around a router, and the drive that carries files. */
	public static Block PRINTER, SWITCH, SPEAKER, MONITOR;
	/** The sixteen dyes in the game's own order; a laptop dyed with one is the block "<dye>_laptop". */
	public static final String[] DYES = {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"};
	public static final Block[] DYED = new Block[DYES.length];
	public static Item USB_DRIVE;
	public static final ResourceKey<Item> USB_KEY = ResourceKey.create(Registries.ITEM, id("usb_drive"));

	/** How far from their laptop somebody may be, in blocks, before they are taken to have got up. */
	private static final double REACH = 8;

	/** Where somebody sits: the world and the place of their laptop. */
	private record Seat(Level level, BlockPos pos) {
	}

	private static volatile Desks desks;
	private static MinecraftServer running;
	private static final Map<UUID, Seat> SEATS = new HashMap<>();
	private static int ticks;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	/** The desks of the server that runs, or null where none does. */
	public static Desks desks() {
		return desks;
	}

	@Override
	public void onInitialize() {
		LAPTOP = Registry.register(BuiltInRegistries.BLOCK, BLOCK_KEY, new LaptopBlock(BlockBehaviour.Properties.of().setId(BLOCK_KEY).strength(1.0f).noOcclusion()));
		LAPTOP_ITEM = Registry.register(BuiltInRegistries.ITEM, ITEM_KEY, new BlockItem(LAPTOP, new Item.Properties().setId(ITEM_KEY).useBlockDescriptionPrefix()));
		ROUTER = Registry.register(BuiltInRegistries.BLOCK, ROUTER_KEY, new RouterBlock(BlockBehaviour.Properties.of().setId(ROUTER_KEY).strength(1.0f).noOcclusion()));
		ROUTER_ITEM = Registry.register(BuiltInRegistries.ITEM, ROUTER_ITEM_KEY, new BlockItem(ROUTER, new Item.Properties().setId(ROUTER_ITEM_KEY).useBlockDescriptionPrefix()));
		PRINTER = gear("printer", properties -> new GearBlock(Gear.PRINTER, new double[][] {{2, 0, 3, 14, 7, 13}, {4, 7, 9, 12, 11, 11}}, properties));
		SWITCH = gear("switch", SwitchBlock::new);
		SPEAKER = gear("speaker", properties -> new GearBlock(Gear.SPEAKER, new double[][] {{4, 0, 4, 12, 12, 12}}, properties));
		MONITOR = gear("monitor", properties -> new GearBlock(Gear.MONITOR, new double[][] {{5, 0, 6, 11, 1, 10}, {7, 1, 7, 9, 4, 9}, {1, 4, 7, 15, 14, 9}}, properties));
		for (int i = 0; i < DYES.length; i++) DYED[i] = gear(DYES[i] + "_laptop", LaptopBlock::new);
		USB_DRIVE = Registry.register(BuiltInRegistries.ITEM, USB_KEY, new Item(new Item.Properties().setId(USB_KEY).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(LAPTOP_ITEM);
			output.accept(ROUTER_ITEM);
			for (Block block : new Block[] {PRINTER, SWITCH, SPEAKER, MONITOR}) output.accept(block.asItem());
			output.accept(USB_DRIVE);
			for (Block block : DYED) output.accept(block.asItem());
		});

		PayloadTypeRegistry.serverboundPlay().register(LaptopPackets.ToServer.TYPE, LaptopPackets.ToServer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LaptopPackets.ToClient.TYPE, LaptopPackets.ToClient.CODEC);

		// "/laptop unlock <player>" takes the password off a desk: for an operator, or from the server's own console.
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> {
			LiteralArgumentBuilder<CommandSourceStack> unlock = Commands.literal("unlock");
			try {
				// A name as plain text: also somebody who is not on the server now.
				unlock.then(Commands.argument("player", StringArgumentType.word()).executes(c -> unlock(c.getSource(), StringArgumentType.getString(c, "player"))));
			} catch (RuntimeException | LinkageError plain) {
				// Newer versions of the game take only its own kinds of argument in a command: there it is a player who is on the server.
				try {
					unlock.then(Commands.argument("player", EntityArgument.player()).executes(c -> unlock(c.getSource(), EntityArgument.getPlayer(c, "player").getScoreboardName())));
				} catch (RuntimeException | LinkageError e) {
					LOGGER.warn("The command \"/laptop unlock\" could not be made in this version of the game: {}", e.toString());
				}
			}
			// "/laptop news <headline>" or "/laptop news <headline> | <more>": news for everybody, without a laptop.
			LiteralArgumentBuilder<CommandSourceStack> news = Commands.literal("news");
			try {
				news.then(Commands.argument("text", StringArgumentType.greedyString()).executes(c -> news(c.getSource(), StringArgumentType.getString(c, "text"))));
			} catch (RuntimeException | LinkageError plain) {
				// Newer versions of the game: its own kind of argument for a line of text.
				try {
					news.then(Commands.argument("text", MessageArgument.message()).executes(c -> news(c.getSource(), MessageArgument.getMessage(c, "text").getString())));
				} catch (RuntimeException | LinkageError e) {
					LOGGER.warn("The command \"/laptop news\" could not be made in this version of the game: {}", e.toString());
				}
			}
			dispatcher.register(Commands.literal("laptop").then(unlock).then(news));
		});
		ServerLifecycleEvents.SERVER_STARTING.register(DynaLaptop::starting);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			Desks last = desks;
			if (last != null) last.flush();
			PhoneLink.stop();
			desks = null;
			running = null;
			SEATS.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			Desks d = desks;
			if (d == null) return;
			UUID id = handler.player.getUUID();
			String name = handler.player.getScoreboardName();
			d.seen(id, name);
			// News that came while they were away: into the chat, once the player is in the world.
			server.execute(() -> {
				Desks now = desks;
				if (now != null && player(id) != null) now.joined(id, name);
			});
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			server.execute(() -> {
				SEATS.remove(id);
				Desks d = desks;
				if (d != null) d.rest(id);
			});
		});
		ServerPlayNetworking.registerGlobalReceiver(LaptopPackets.ToServer.TYPE, (packet, context) -> {
			ServerPlayer player = context.player();
			String text = packet.text();
			context.server().execute(() -> fromScreen(player, text));
		});
		ServerTickEvents.END_SERVER_TICK.register(DynaLaptop::tick);
	}

	private static int news(CommandSourceStack source, String text) {
		ServerPlayer asking = null;
		try {
			asking = source.getPlayerOrException();
		} catch (CommandSyntaxException e) {
			// The console publishes: it may.
		}
		Desks d = desks;
		MinecraftServer s = running;
		String says;
		if (d == null || s == null) says = "No world runs.";
		else if (asking != null && !McGear.admin(s, asking)) says = "Only the operators of this server publish news.";
		else {
			int bar = text.indexOf('|');
			String why = d.publish(asking == null ? "Server" : asking.getScoreboardName(), bar < 0 ? text : text.substring(0, bar), bar < 0 ? "" : text.substring(bar + 1));
			says = why == null ? "Published: everybody on the server has it in the chat, and it is in the News app." : why;
		}
		if (asking != null) asking.sendSystemMessage(Component.literal(says));
		else LOGGER.info(says);
		return 1;
	}

	private static int unlock(CommandSourceStack source, String name) {
		ServerPlayer asking = null;
		try {
			asking = source.getPlayerOrException();
		} catch (CommandSyntaxException e) {
			// The console asks: it may.
		}
		Desks d = desks;
		MinecraftServer s = running;
		String says;
		if (d == null || s == null) says = "No world runs.";
		else if (asking != null && !McGear.admin(s, asking)) says = "Only an operator takes a password off a desk.";
		else says = d.unlockDesk(name) ? "The desk of " + name + " has no password now." : "No desk of a player named " + name + " is known here.";
		if (asking != null) asking.sendSystemMessage(Component.literal(says));
		else LOGGER.info(says);
		return 1;
	}

	/** Registers a block of this mod (a thing that stands around a router, a dyed laptop), and the item that puts it down. */
	private static Block gear(String name, java.util.function.Function<BlockBehaviour.Properties, Block> make) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, make.apply(BlockBehaviour.Properties.of().setId(key).strength(1.0f).noOcclusion()));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id(name));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		return block;
	}

	/** The world a place is in, or null when it is not there (any more). */
	private static ServerLevel level(Place place) {
		MinecraftServer s = running;
		Identifier id = s == null || place == null ? null : Identifier.tryParse(place.world());
		return id == null ? null : s.getLevel(ResourceKey.create(Registries.DIMENSION, id));
	}

	private static BlockPos pos(Place place) {
		return new BlockPos(place.x(), place.y(), place.z());
	}

	private static void starting(MinecraftServer server) {
		running = server;
		SEATS.clear();
		desks = new Desks(server.getWorldPath(LevelResource.ROOT).resolve("dynalaptop"), new Desks.Out() {
			@Override
			public void send(UUID to, String text) {
				ServerPlayer p = player(to);
				if (p == null) return;
				try {
					if (ServerPlayNetworking.canSend(p, LaptopPackets.ToClient.TYPE)) ServerPlayNetworking.send(p, new LaptopPackets.ToClient(text));
				} catch (RuntimeException e) {
					LOGGER.warn("A line for {}'s laptop could not be sent: {}", p.getScoreboardName(), e.toString());
				}
			}

			@Override
			public void tell(UUID to, String text) {
				ServerPlayer p = player(to);
				if (p != null) p.sendSystemMessage(Component.literal(text));
			}

			@Override
			public List<UUID> online() {
				List<UUID> all = new ArrayList<>();
				MinecraftServer s = running;
				if (s != null) for (ServerPlayer p : s.getPlayerList().getPlayers()) all.add(p.getUUID());
				return all;
			}

			@Override
			public void lid(UUID player) {
				Seat seat = SEATS.get(player);
				if (seat != null) moveLid(seat.level(), seat.pos(), false);
			}

			@Override
			public void warn(String text) {
				LOGGER.warn(text);
			}

			@Override
			public List<String> world(UUID reader) {
				return worldNow(reader);
			}

			@Override
			public String printBook(UUID who, Place printer, String title, List<String> pages) {
				ServerPlayer p = player(who);
				ServerLevel level = level(printer);
				return p == null || level == null ? "The printer cannot be reached." : McGear.printBook(p, level, pos(printer), title, pages);
			}

			@Override
			public String printMap(UUID who, Place printer, String title, byte[] colours) {
				ServerPlayer p = player(who);
				ServerLevel level = level(printer);
				return p == null || level == null ? "The printer cannot be reached." : McGear.printMap(p, level, pos(printer), title, colours);
			}

			@Override
			public void power(Place node, boolean on) {
				ServerLevel level = level(node);
				if (level != null) McGear.power(level, pos(node), on);
			}

			@Override
			public void note(Place at, int note) {
				ServerLevel level = level(at);
				if (level != null) McGear.note(level, pos(at), note);
			}

			@Override
			public List<Desks.Box> boxes(Place centre, int range) {
				ServerLevel level = level(centre);
				return level == null ? List.of() : McGear.boxes(level, centre.world(), centre, range);
			}

			@Override
			public void glow(Place box) {
				ServerLevel level = level(box);
				if (level != null) McGear.glow(level, pos(box));
			}

			@Override
			public long[] sky(UUID reader) {
				ServerPlayer p = player(reader);
				return p == null ? null : McGear.sky(p);
			}

			@Override
			public int carried(UUID who, String item) {
				ServerPlayer p = player(who);
				return p == null ? 0 : McGear.carried(p, item);
			}

			@Override
			public boolean take(UUID who, String item, int n) {
				ServerPlayer p = player(who);
				return p != null && McGear.take(p, item, n);
			}

			@Override
			public void give(UUID who, String item, int n) {
				ServerPlayer p = player(who);
				if (p != null) McGear.give(p, item, n);
			}

			@Override
			public boolean admin(UUID who) {
				ServerPlayer p = player(who);
				MinecraftServer s = running;
				return p != null && s != null && McGear.admin(s, p);
			}

			@Override
			public List<String> usb(UUID who) {
				ServerPlayer p = player(who);
				return p == null ? null : McGear.usb(p);
			}

			@Override
			public boolean usb(UUID who, List<String> lines) {
				ServerPlayer p = player(who);
				if (p == null) return false;
				List<String> names = new ArrayList<>();
				for (Desk.File f : Desk.files(lines)) names.add(f.name());
				return McGear.usb(p, lines, names);
			}
		}, System::currentTimeMillis);
		if (PhoneLink.start(desks)) LOGGER.info("Dyna Laptop found the Pocket Phone: Dyna Cloud sign-in and the shared drive are on");
	}

	/** What the page world.dyna says: the day and the hour where the reader is, the weather, who is on. */
	private static List<String> worldNow(UUID reader) {
		List<String> out = new ArrayList<>();
		MinecraftServer s = running;
		ServerPlayer p = player(reader);
		if (s == null || p == null) return out;
		try {
			Level level = p.level();
			// The game's clock has had more than one name: it is asked for by the name it has here, and left out where it has none.
			long time = -1;
			for (String name : new String[] {"getDefaultClockTime", "getDayTime"}) {
				try {
					time = ((Number) level.getClass().getMethod(name).invoke(level)).longValue();
					break;
				} catch (ReflectiveOperationException | RuntimeException e) {
					// The next name.
				}
			}
			if (time >= 0) {
				long hour = (time / 1000 + 6) % 24, minute = time % 1000 * 60 / 1000;
				out.add("Day " + (time / 24000 + 1) + ", " + String.format("%02d:%02d", hour, minute));
			}
			out.add(level.isThundering() ? "A thunderstorm" : level.isRaining() ? "Rain" : "Clear sky");
			out.add("You are at " + p.blockPosition().getX() + ", " + p.blockPosition().getY() + ", " + p.blockPosition().getZ() + " in " + world(level).replace("minecraft:", "").replace('_', ' '));
			List<String> names = new ArrayList<>();
			for (ServerPlayer other : s.getPlayerList().getPlayers()) names.add(other.getScoreboardName());
			out.add("On the server (" + names.size() + "): " + String.join(", ", names));
			Desks d = desks;
			if (d != null) out.add("Routers in this world and the others: " + d.routers().count());
		} catch (RuntimeException e) {
			LOGGER.warn("The page about the world could not be written: {}", e.toString());
		}
		return out;
	}

	private static String world(Level level) {
		return level.dimension().identifier().toString();
	}

	private static Place place(Level level, BlockPos pos) {
		return new Place(world(level), pos.getX(), pos.getY(), pos.getZ());
	}

	/** A player put a router down: it is theirs. */
	static void routerPlaced(Level level, BlockPos pos, Player player) {
		Desks d = desks;
		if (d == null) return;
		d.seen(player.getUUID(), player.getScoreboardName());
		d.routerPlaced(place(level, pos), player.getUUID(), player.getScoreboardName());
	}

	/** The router there is no more (broken, blown up, pushed away). */
	static void routerRemoved(Level level, BlockPos pos) {
		Desks d = desks;
		if (d != null) d.routerRemoved(place(level, pos));
	}

	/** A player put a printer, a switch, a speaker or a monitor down: it is theirs. */
	static void gearPlaced(Level level, BlockPos pos, String kind, Player player) {
		Desks d = desks;
		if (d == null) return;
		d.seen(player.getUUID(), player.getScoreboardName());
		d.gearPlaced(place(level, pos), kind, player.getUUID(), player.getScoreboardName());
	}

	static void gearRemoved(Level level, BlockPos pos) {
		Desks d = desks;
		if (d != null) d.gearRemoved(place(level, pos));
	}

	/** A right click on such a thing: what it is and whose. One that no player put down belongs to whoever touches it first. */
	static void gearUsed(Level level, BlockPos pos, String kind, Player player) {
		Desks d = desks;
		if (d == null || !(player instanceof ServerPlayer p)) return;
		Place place = place(level, pos);
		if (d.gear().at(place) == null) gearPlaced(level, pos, kind, player);
		String says = d.gearSays(place);
		if (says != null) p.sendSystemMessage(Component.literal(says));
	}

	/** A right click on a router: whose it is. One that no player put down (a command did) belongs to whoever touches it first. */
	static void routerUsed(Level level, BlockPos pos, Player player) {
		Desks d = desks;
		if (d == null || !(player instanceof ServerPlayer p)) return;
		Place place = place(level, pos);
		if (d.routers().at(place) == null) routerPlaced(level, pos, player);
		String says = d.routerSays(place, p.getUUID());
		if (says != null) p.sendSystemMessage(Component.literal(says));
	}

	private static ServerPlayer player(UUID id) {
		MinecraftServer s = running;
		return s == null ? null : s.getPlayerList().getPlayer(id);
	}

	/** Opens or shuts the lid of the laptop at that place, if one is there, with the sound of it. */
	private static void moveLid(Level level, BlockPos pos, boolean open) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof LaptopBlock) || state.getValue(LaptopBlock.OPEN) == open) return;
		level.setBlock(pos, state.setValue(LaptopBlock.OPEN, open), 3);
		level.playSound(null, pos, open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, open ? 1.5f : 1.3f);
	}

	/** A right click on a laptop, on the server. */
	static void used(BlockState state, Level level, BlockPos pos, Player player) {
		Desks d = desks;
		if (d == null || !(player instanceof ServerPlayer p)) return;
		boolean open = state.getValue(LaptopBlock.OPEN);
		if (p.isShiftKeyDown()) {
			// Sneaking: only the lid. Whoever sits at it when it shuts gets up.
			moveLid(level, pos, !open);
			if (open) rise(level, pos);
			return;
		}
		if (!ServerPlayNetworking.canSend(p, LaptopPackets.ToClient.TYPE)) {
			p.sendSystemMessage(Component.literal("The laptop needs the mod Dyna Laptop in your own game, too."));
			return;
		}
		moveLid(level, pos, true);
		SEATS.put(p.getUUID(), new Seat(level, pos.immutable()));
		d.open(p.getUUID(), p.getScoreboardName(), place(level, pos));
	}

	/** Everybody who sits at the laptop at that place gets up: their screen goes. */
	private static void rise(Level level, BlockPos pos) {
		Desks d = desks;
		SEATS.entrySet().removeIf(e -> {
			if (e.getValue().level() != level || !e.getValue().pos().equals(pos)) return false;
			if (d != null) {
				d.left(e.getKey());
				ServerPlayer p = player(e.getKey());
				if (p != null && ServerPlayNetworking.canSend(p, LaptopPackets.ToClient.TYPE)) ServerPlayNetworking.send(p, new LaptopPackets.ToClient(Wire.CLOSE));
			}
			return true;
		});
	}

	private static void fromScreen(ServerPlayer player, String text) {
		Desks d = desks;
		if (d == null || text == null) return;
		UUID id = player.getUUID();
		d.received(id, player.getScoreboardName(), text);
		if (!d.sitting(id)) SEATS.remove(id);
	}

	/** Twice a second: whoever sits at a laptop that is gone, shut, or far away, gets up. */
	private static void tick(MinecraftServer server) {
		Desks d = desks;
		if (d == null) return;
		d.tick();
		if (++ticks % 100 == 0) sweep(server, d);
		if (ticks % 10 != 0 || SEATS.isEmpty()) return;
		Map<UUID, Seat> gone = null;
		for (Map.Entry<UUID, Seat> e : SEATS.entrySet()) {
			Seat seat = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			boolean stays = p != null && d.sitting(e.getKey()) && p.level() == seat.level()
					&& p.distanceToSqr(seat.pos().getX() + 0.5, seat.pos().getY() + 0.5, seat.pos().getZ() + 0.5) <= REACH * REACH;
			if (stays) {
				BlockState state = seat.level().getBlockState(seat.pos());
				stays = state.getBlock() instanceof LaptopBlock && state.getValue(LaptopBlock.OPEN);
			}
			if (!stays) {
				if (gone == null) gone = new HashMap<>();
				gone.put(e.getKey(), seat);
			}
		}
		if (gone == null) return;
		for (UUID id : gone.keySet()) {
			SEATS.remove(id);
			if (!d.sitting(id)) continue;
			d.left(id);
			ServerPlayer p = server.getPlayerList().getPlayer(id);
			if (p != null && ServerPlayNetworking.canSend(p, LaptopPackets.ToClient.TYPE)) ServerPlayNetworking.send(p, new LaptopPackets.ToClient(Wire.CLOSE));
		}
	}

	/** Every five seconds: a router whose block is gone without a word (a command took it) is forgotten. */
	private static void sweep(MinecraftServer server, Desks d) {
		List<Place> gone = null;
		for (Routers.Router r : d.routers().all()) {
			Identifier id = Identifier.tryParse(r.place.world());
			ServerLevel level = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
			if (level == null) continue;
			BlockPos pos = new BlockPos(r.place.x(), r.place.y(), r.place.z());
			// A part of the world that is not loaded says nothing about what stands there.
			if (level.isLoaded(pos) && !(level.getBlockState(pos).getBlock() instanceof RouterBlock)) {
				if (gone == null) gone = new ArrayList<>();
				gone.add(r.place);
			}
		}
		if (gone != null) for (Place place : gone) d.routerRemoved(place);
		gone = null;
		for (Gear.Device g : d.gear().all()) {
			Identifier id = Identifier.tryParse(g.place.world());
			ServerLevel level = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
			if (level == null) continue;
			BlockPos pos = new BlockPos(g.place.x(), g.place.y(), g.place.z());
			if (level.isLoaded(pos) && !(level.getBlockState(pos).getBlock() instanceof GearBlock)) {
				if (gone == null) gone = new ArrayList<>();
				gone.add(g.place);
			}
		}
		if (gone != null) for (Place place : gone) d.gearRemoved(place);
	}

	/** For the test in the game: how many players sit at a laptop. */
	public static int seated() {
		return SEATS.size();
	}
}
