package com.dynacrown.dynalaptop;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.core.PhoneLink;
import com.dynacrown.dynalaptop.core.Place;
import com.dynacrown.dynalaptop.core.Routers;
import com.dynacrown.dynalaptop.core.Wire;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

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
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(LAPTOP_ITEM);
			output.accept(ROUTER_ITEM);
		});

		PayloadTypeRegistry.serverboundPlay().register(LaptopPackets.ToServer.TYPE, LaptopPackets.ToServer.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(LaptopPackets.ToClient.TYPE, LaptopPackets.ToClient.CODEC);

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
			if (d != null) d.seen(handler.player.getUUID(), handler.player.getScoreboardName());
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
	}

	/** For the test in the game: how many players sit at a laptop. */
	public static int seated() {
		return SEATS.size();
	}
}
