package com.dynacrown.pocketphone;

import java.util.function.Function;
import java.util.function.Supplier;

import com.dynacrown.pocketphone.core.LockBook;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * DynaLock in the world: which blocks carry a lock, the right click that puts one on or is stopped
 * by one, and the hands that swing doors shut. What a lock is and whom it lets through is decided
 * by {@link LockBook}, which knows no Minecraft.
 */
public final class McLocks {
	/** What kind of block can be locked. */
	public enum Kind {
		/** A door, trapdoor or fence gate. */
		SWINGS,
		/** A chest, barrel, shulker box, furnace, hopper, dispenser and the like. */
		HOLDS
	}

	private static Supplier<LockBook> book = () -> null;
	private static Supplier<MinecraftServer> server = () -> null;

	private McLocks() {
	}

	/** Whether a lock can go on this block, and of which kind; null when it cannot. */
	public static Kind kind(Level level, BlockPos pos, BlockState state) {
		Block b = state.getBlock();
		if (b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock) return Kind.SWINGS;
		if (state.hasBlockEntity() && level.getBlockEntity(pos) instanceof BaseContainerBlockEntity) return Kind.HOLDS;
		return null;
	}

	/** The other block that belongs to this one: the second half of a door or of a double chest. Null when it stands alone. */
	private static BlockPos partner(BlockPos pos, BlockState state) {
		Block b = state.getBlock();
		if (b instanceof DoorBlock && state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)) {
			return state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos.above();
		}
		if (b instanceof ChestBlock && state.hasProperty(BlockStateProperties.CHEST_TYPE) && state.getValue(BlockStateProperties.CHEST_TYPE) != ChestType.SINGLE) {
			return ChestBlock.getConnectedBlockPos(pos, state);
		}
		return null;
	}

	/**
	 * The one place a lock on this block is kept under. A door is known by its lower half. A double chest
	 * by the half that already has a lock (a single chest may have been locked before its neighbour was
	 * put next to it), else by the half with the smaller coordinates.
	 */
	static BlockPos place(LockBook locks, String dim, BlockPos pos, BlockState state) {
		BlockPos other = partner(pos, state);
		if (other == null) return pos;
		if (state.getBlock() instanceof DoorBlock) return other.getY() < pos.getY() ? other : pos;
		if (locks.locked(dim, pos.getX(), pos.getY(), pos.getZ())) return pos;
		if (locks.locked(dim, other.getX(), other.getY(), other.getZ())) return other;
		boolean otherFirst = other.getX() != pos.getX() ? other.getX() < pos.getX() : other.getZ() < pos.getZ();
		return otherFirst ? other : pos;
	}

	/** The last world asked about, and its name: hoppers ask often, and the name is the same every time. */
	private static Level dimOf;
	private static String dimName = "";

	static String dim(Level level) {
		if (level != dimOf) {
			dimName = level.dimension().identifier().toString();
			dimOf = level;
		}
		return dimName;
	}

	/** The world has stopped: nothing of it is held on to. */
	static void stop() {
		dimOf = null;
		dimName = "";
		own = false;
		passTick = -1;
	}

	/** The places where the locks hold on to the game, by the name of what each one stops. */
	private static final String[][] GUARDS = {
			{"mobs, redstone, fire and digging", "net.minecraft.world.level.Level", "pocketphone$keepBlock"},
			{"mobs that break blocks whole", "net.minecraft.world.level.Level", "pocketphone$keepWhole"},
			{"hoppers that give", "net.minecraft.world.level.block.entity.HopperBlockEntity", "pocketphone$notIntoLocked"},
			{"hoppers and hopper minecarts that take", "net.minecraft.world.level.block.entity.HopperBlockEntity", "pocketphone$notOutOfLocked"},
			{"droppers and crafters", "net.minecraft.world.level.block.entity.HopperBlockEntity", "pocketphone$notFound"},
			{"explosions", "net.minecraft.world.level.ServerExplosion", "pocketphone$spare"},
			{"pistons", "net.minecraft.world.level.block.piston.PistonStructureResolver", "pocketphone$stay"},
			{"things dropping out of a block that stays", "net.minecraft.world.level.block.Block", "pocketphone$noDropsPlain"},
			{"things dropping out of a block a piston meets", "net.minecraft.world.level.block.Block", "pocketphone$noDropsPushed"},
			{"things dropping out of a block a mob breaks", "net.minecraft.world.level.block.Block", "pocketphone$noDropsBroken"},
			{"copper golems", "net.minecraft.world.entity.ai.behavior.TransportItemsBetweenContainers", "pocketphone$notThisChest"},
	};

	/**
	 * Which of the guards are not in place, by name; empty when all are. A guard is a piece of code
	 * put into the game's own; another mod or a later version of the game can keep one out, and then
	 * the log says which, instead of a lock quietly holding less than it promises.
	 */
	public static String missingGuards() {
		StringBuilder out = new StringBuilder();
		for (String[] g : GUARDS) {
			boolean there = false;
			try {
				for (java.lang.reflect.Method m : Class.forName(g[1]).getDeclaredMethods()) {
					if (m.getName().contains(g[2])) {
						there = true;
						break;
					}
				}
			} catch (ClassNotFoundException | LinkageError | RuntimeException e) {
				there = false;
			}
			if (!there) out.append(out.length() == 0 ? "" : "; ").append(g[0]);
		}
		return out.toString();
	}

	/**
	 * True when {@code lookup} is the place where Fabric and other mods ask for the things in a block,
	 * and the block there has a lock. {@code state} may be null: then the world is asked.
	 */
	public static boolean keepsOut(Object lookup, Level level, BlockPos pos, BlockState state) {
		LockBook locks = book.get();
		if (locks == null || locks.count() == 0 || level == null || pos == null) return false;
		try {
			if (lookup != ItemStorage.SIDED) return false;
			return locked(level, pos, state != null ? state : level.getBlockState(pos));
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** True while a lock itself swings its door: that is the one hand a locked door obeys. */
	private static boolean own;
	/** The lock a player was let through, and the tick of the game it happened in. */
	private static String passDim = "";
	private static long passAt;
	private static int passTick = -1;

	/** A player the lock lets through has clicked: what that click does to the block, in this tick, is allowed. */
	private static void pass(String dim, BlockPos at) {
		MinecraftServer running = server.get();
		passDim = dim;
		passAt = at.asLong();
		passTick = running == null ? -1 : running.getTickCount();
	}

	/**
	 * Whether a locked block stands in the way of a change to the world. {@code to} is what the block
	 * at {@code pos} is about to become; null when it is about to be taken away.
	 *
	 * <p>A block with a lock on it is not taken away and not replaced: not by a zombie, an explosion,
	 * a piston, fire, or the block under it going. A door, trapdoor or gate with a lock is moved only
	 * by the lock itself and by a player the lock lets through: not by redstone, not by a villager.
	 * Everything else about the block may change (a furnace lights, a chest gets a neighbour). What
	 * an operator does by command is not stopped.
	 */
	public static boolean keeps(Level level, BlockPos pos, BlockState to) {
		LockBook locks = book.get();
		if (own || locks == null || locks.count() == 0 || level == null || pos == null || level.isClientSide()) return false;
		MinecraftServer running = server.get();
		if (running == null || !running.isSameThread()) return false;
		try {
			BlockState from = level.getBlockState(pos);
			Block b = from.getBlock();
			boolean swings = b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock;
			if (!swings && !from.hasBlockEntity()) return false;
			String dim = dim(level);
			BlockPos at = place(locks, dim, pos, from);
			if (!locks.locked(dim, at.getX(), at.getY(), at.getZ())) return false;
			if (to != null && to.getBlock() == b) {
				if (!swings || !from.hasProperty(BlockStateProperties.OPEN) || !to.hasProperty(BlockStateProperties.OPEN)
						|| from.getValue(BlockStateProperties.OPEN).equals(to.getValue(BlockStateProperties.OPEN))) {
					return false;
				}
				if (passTick == running.getTickCount() && passAt == at.asLong() && passDim.equals(dim)) return false;
			}
			return !byCommand();
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** The same for a block that is about to be taken away, pushed or blown up. */
	public static boolean keeps(Level level, BlockPos pos) {
		return keeps(level, pos, null);
	}

	/** True when one of these blocks has a lock that keeps it where it is. */
	public static boolean keepsAny(Level level, java.util.List<BlockPos> places) {
		LockBook locks = book.get();
		if (locks == null || locks.count() == 0 || places == null) return false;
		for (int i = 0; i < places.size(); i++) {
			if (keeps(level, places.get(i))) return true;
		}
		return false;
	}

	/** The blocks an explosion may blow away: the given ones without those that have a lock. Null when none has. */
	public static java.util.List<BlockPos> spared(Level level, java.util.List<BlockPos> hit) {
		LockBook locks = book.get();
		if (locks == null || locks.count() == 0 || hit == null || hit.isEmpty()) return null;
		java.util.List<BlockPos> out = null;
		for (int i = 0; i < hit.size(); i++) {
			BlockPos pos = hit.get(i);
			if (keeps(level, pos)) {
				if (out == null) out = new java.util.ArrayList<>(hit.subList(0, i));
			} else if (out != null) {
				out.add(pos);
			}
		}
		return out;
	}

	/** True when a command is at work: looked at only when a locked block is about to change, which is rare. */
	private static boolean byCommand() {
		return StackWalker.getInstance().walk(frames -> frames.limit(96).anyMatch(f -> {
			String c = f.getClassName();
			return c.startsWith("net.minecraft.server.commands.") || c.startsWith("net.minecraft.commands.");
		}));
	}

	/** True when the hopper at {@code pos} points at a block with a lock: it gives nothing to it. */
	public static boolean hopperGives(Level level, BlockPos pos) {
		LockBook locks = book.get();
		if (locks == null || locks.count() == 0 || level == null || pos == null) return false;
		try {
			BlockState hopper = level.getBlockState(pos);
			if (!hopper.hasProperty(BlockStateProperties.FACING_HOPPER)) return false;
			BlockPos to = pos.relative(hopper.getValue(BlockStateProperties.FACING_HOPPER));
			return locked(level, to, level.getBlockState(to));
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** True when the block above a hopper (or a hopper minecart) standing at these coordinates has a lock: it takes nothing out of it. */
	public static boolean hopperTakes(Level level, double x, double y, double z) {
		LockBook locks = book.get();
		if (locks == null || locks.count() == 0 || level == null) return false;
		try {
			BlockPos from = BlockPos.containing(x, y + 1.0, z);
			return locked(level, from, level.getBlockState(from));
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** True when the block at this place has a lock, open or not. Hoppers ask before they take or give. */
	public static boolean locked(Level level, BlockPos pos, BlockState state) {
		LockBook locks = book.get();
		if (locks == null || locks.count() == 0 || level.isClientSide()) return false;
		// The locks are kept by the server's own thread; whoever asks from another one is not answered.
		MinecraftServer running = server.get();
		if (running == null || !running.isSameThread()) return false;
		try {
			String dim = dim(level);
			BlockPos at = place(locks, dim, pos, state);
			return locks.locked(dim, at.getX(), at.getY(), at.getZ());
		} catch (RuntimeException e) {
			return false;
		}
	}

	private static ServerLevel level(String dim) {
		MinecraftServer s = server.get();
		if (s == null) return null;
		Identifier id = Identifier.tryParse(dim);
		return id == null ? null : s.getLevel(ResourceKey.create(Registries.DIMENSION, id));
	}

	/** The world as the locks see it. */
	static LockBook.Doors doors(Function<String, ServerPlayer> players) {
		return new LockBook.Doors() {
			@Override
			public String blockAt(String dim, int x, int y, int z) {
				ServerLevel level = level(dim);
				BlockPos pos = new BlockPos(x, y, z);
				// A part of the world that is not loaded says nothing about what stands there.
				if (level == null || !level.isLoaded(pos)) return null;
				return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
			}

			@Override
			public Boolean open(String dim, int x, int y, int z) {
				ServerLevel level = level(dim);
				BlockPos pos = new BlockPos(x, y, z);
				if (level == null || !level.isLoaded(pos)) return null;
				BlockState state = level.getBlockState(pos);
				return state.hasProperty(BlockStateProperties.OPEN) ? state.getValue(BlockStateProperties.OPEN) : null;
			}

			@Override
			public void swing(String dim, int x, int y, int z, boolean open) {
				ServerLevel level = level(dim);
				BlockPos pos = new BlockPos(x, y, z);
				if (level == null || !level.isLoaded(pos)) return;
				BlockState state = level.getBlockState(pos);
				if (!state.hasProperty(BlockStateProperties.OPEN) || state.getValue(BlockStateProperties.OPEN) == open) return;
				Block b = state.getBlock();
				// The lock's own hand: the one thing a locked door moves for.
				own = true;
				try {
					if (b instanceof DoorBlock door) {
						// The door's own way: both halves, and the sound the door makes.
						door.setOpen(null, level, state, pos, open);
					} else if (b instanceof TrapDoorBlock || b instanceof FenceGateBlock) {
						level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, open), Block.UPDATE_ALL);
						boolean trap = b instanceof TrapDoorBlock;
						level.playSound(null, pos, open ? (trap ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_DOOR_OPEN) : (trap ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_DOOR_CLOSE),
								SoundSource.BLOCKS, 0.7f, 1.2f);
					}
				} finally {
					own = false;
				}
			}

			@Override
			public void closeScreen(String player) {
				ServerPlayer p = players.apply(player);
				if (p != null && p.containerMenu != p.inventoryMenu) p.closeContainer();
			}

			@Override
			public void say(String player, String text) {
				ServerPlayer p = players.apply(player);
				if (p == null) return;
				p.sendOverlayMessage(Component.literal(text));
				// The rattle of a locked chest, for the one who tried.
				if (text.startsWith("Locked")) p.level().playSound(null, p.blockPosition(), SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 0.6f, 1f);
			}
		};
	}

	/**
	 * Hooks the locks into the game. {@code locks} gives the book of the running world, or null when no
	 * world runs.
	 */
	static void start(Supplier<LockBook> locks, Supplier<MinecraftServer> running) {
		book = locks;
		server = running;
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			// On the player's own computer this runs too; there the client side decides (see PocketPhoneClient).
			if (level.isClientSide() || !(player instanceof ServerPlayer sp) || player.isSpectator()) return InteractionResult.PASS;
			LockBook b = book.get();
			if (b == null) return InteractionResult.PASS;
			try {
				BlockPos pos = hit.getBlockPos();
				BlockState state = level.getBlockState(pos);
				Kind kind = kind(level, pos, state);
				if (kind == null) return InteractionResult.PASS;
				String dim = dim(level);
				BlockPos at = place(b, dim, pos, state);
				boolean arm = player.isShiftKeyDown() && player.getItemInHand(hand).getItem() == PocketPhone.PHONE;
				BlockState named = level.getBlockState(at);
				LockBook.Use use = b.use(sp.getUUID().toString(), dim, at.getX(), at.getY(), at.getZ(),
						BuiltInRegistries.BLOCK.getKey(named.getBlock()).toString(), named.getBlock().getName().getString(), kind == Kind.SWINGS, arm);
				if (use != LockBook.Use.STOP) {
					// Let through: what this click does to the door is the player's doing, not a stranger's.
					pass(dim, at);
					return InteractionResult.PASS;
				}
				// The player's game has swung the door already, in its own picture of the world: it is told how things are.
				sp.connection.send(new ClientboundBlockUpdatePacket(level, pos));
				BlockPos other = partner(pos, state);
				if (other != null) sp.connection.send(new ClientboundBlockUpdatePacket(level, other));
				return InteractionResult.FAIL;
			} catch (RuntimeException e) {
				PocketPhone.LOGGER.warn("A lock could not be asked: {}", e.toString());
				return InteractionResult.PASS;
			}
		});
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, entity) -> {
			LockBook b = book.get();
			if (b == null || level.isClientSide() || b.count() == 0) return true;
			try {
				String dim = dim(level);
				BlockPos at = place(b, dim, pos, state);
				return b.mayBreak(player.getUUID().toString(), dim, at.getX(), at.getY(), at.getZ());
			} catch (RuntimeException e) {
				return true;
			}
		});
	}
}
