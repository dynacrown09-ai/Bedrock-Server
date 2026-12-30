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
				if (b instanceof DoorBlock door) {
					// The door's own way: both halves, and the sound the door makes.
					door.setOpen(null, level, state, pos, open);
				} else if (b instanceof TrapDoorBlock || b instanceof FenceGateBlock) {
					level.setBlock(pos, state.setValue(BlockStateProperties.OPEN, open), Block.UPDATE_ALL);
					boolean trap = b instanceof TrapDoorBlock;
					level.playSound(null, pos, open ? (trap ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_DOOR_OPEN) : (trap ? SoundEvents.IRON_TRAPDOOR_CLOSE : SoundEvents.IRON_DOOR_CLOSE),
							SoundSource.BLOCKS, 0.7f, 1.2f);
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
				if (use != LockBook.Use.STOP) return InteractionResult.PASS;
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
