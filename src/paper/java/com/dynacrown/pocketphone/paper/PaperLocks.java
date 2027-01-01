package com.dynacrown.pocketphone.paper;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.dynacrown.pocketphone.core.LockBook;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.type.Chest;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Gate;
import org.bukkit.block.data.type.TrapDoor;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.block.BlockRedstoneEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/**
 * DynaLock on a Paper server: where the locks hold on to the world. What {@code McLocks} is on a
 * Fabric server, done with what a plugin is told by the server: a locked block is not opened by a
 * stranger, not broken, not blown up, not burnt, not pushed by a piston, not emptied by a hopper,
 * and a locked door is not swung by redstone. What goes on and off, and who is let in, is decided
 * by {@link LockBook}.
 */
final class PaperLocks implements Listener, LockBook.Doors {
	private final Supplier<LockBook> book;
	private final Predicate<ItemStack> phone;
	/** True while a lock itself swings its door: the one hand a locked door obeys. */
	private boolean own;

	PaperLocks(Supplier<LockBook> book, Predicate<ItemStack> phone) {
		this.book = book;
		this.phone = phone;
	}

	// ---------------------------------------------------------------- the world as the locks see it

	private static String dim(World world) {
		return world.getKey().toString();
	}

	private static Block block(String dim, int x, int y, int z) {
		NamespacedKey key = NamespacedKey.fromString(dim);
		World world = key == null ? null : Bukkit.getWorld(key);
		// A part of the world that is not loaded says nothing about what stands there.
		if (world == null || y < world.getMinHeight() || y >= world.getMaxHeight() || !world.isChunkLoaded(x >> 4, z >> 4)) return null;
		return world.getBlockAt(x, y, z);
	}

	private static Player player(String id) {
		try {
			return Bukkit.getPlayer(UUID.fromString(id));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	@Override
	public String blockAt(String dim, int x, int y, int z) {
		Block b = block(dim, x, y, z);
		return b == null ? null : b.getType().getKey().toString();
	}

	@Override
	public Boolean open(String dim, int x, int y, int z) {
		Block b = block(dim, x, y, z);
		return b != null && b.getBlockData() instanceof Openable o ? o.isOpen() : null;
	}

	@Override
	public void swing(String dim, int x, int y, int z, boolean open) {
		Block b = block(dim, x, y, z);
		if (b == null || !(b.getBlockData() instanceof Openable o) || o.isOpen() == open) return;
		own = true;
		try {
			o.setOpen(open);
			b.setBlockData(o, true);
			// A door is two blocks: the other half swings along.
			Block other = partner(b, o);
			if (other != null && o instanceof Door && other.getBlockData() instanceof Door half && half.isOpen() != open) {
				half.setOpen(open);
				other.setBlockData(half, true);
			}
			boolean trap = o instanceof TrapDoor;
			b.getWorld().playSound(b.getLocation().add(0.5, 0.5, 0.5), open ? (trap ? Sound.BLOCK_IRON_TRAPDOOR_OPEN : Sound.BLOCK_IRON_DOOR_OPEN) : (trap ? Sound.BLOCK_IRON_TRAPDOOR_CLOSE : Sound.BLOCK_IRON_DOOR_CLOSE), 0.7f, 1.2f);
		} finally {
			own = false;
		}
	}

	@Override
	public void closeScreen(String player) {
		Player p = player(player);
		if (p != null) p.closeInventory();
	}

	@Override
	public void say(String player, String text) {
		Player p = player(player);
		if (p == null) return;
		p.sendActionBar(text);
		// The rattle of a locked chest, for the one who tried.
		if (text.startsWith("Locked")) p.getWorld().playSound(p.getLocation(), Sound.BLOCK_CHEST_LOCKED, 0.6f, 1f);
	}

	// ---------------------------------------------------------------- which block a lock is on

	private static boolean swings(BlockData data) {
		return data instanceof Door || data instanceof TrapDoor || data instanceof Gate;
	}

	/** Whether a lock can go on this block: a door, trapdoor or gate, or something that holds things. */
	private static boolean lockable(Block b, BlockData data) {
		return swings(data) || b.getState(false) instanceof Container;
	}

	private static BlockFace clockwise(BlockFace f) {
		return switch (f) {
			case NORTH -> BlockFace.EAST;
			case EAST -> BlockFace.SOUTH;
			case SOUTH -> BlockFace.WEST;
			default -> BlockFace.NORTH;
		};
	}

	/** The other block that belongs to this one: the second half of a door or of a double chest. Null when it stands alone. */
	private static Block partner(Block b, BlockData data) {
		if (data instanceof Door door) return b.getRelative(door.getHalf() == Bisected.Half.TOP ? BlockFace.DOWN : BlockFace.UP);
		if (data instanceof Chest chest && chest.getType() != Chest.Type.SINGLE) {
			BlockFace side = clockwise(chest.getFacing());
			return b.getRelative(chest.getType() == Chest.Type.LEFT ? side : side.getOppositeFace());
		}
		return null;
	}

	/** The one place a lock on this block is kept under; the same rule as on a Fabric server. */
	private static Block place(LockBook locks, Block b, BlockData data) {
		Block other = partner(b, data);
		if (other == null) return b;
		if (data instanceof Door) return other.getY() < b.getY() ? other : b;
		String dim = dim(b.getWorld());
		if (locks.locked(dim, b.getX(), b.getY(), b.getZ())) return b;
		if (locks.locked(dim, other.getX(), other.getY(), other.getZ())) return other;
		boolean otherFirst = other.getX() != b.getX() ? other.getX() < b.getX() : other.getZ() < b.getZ();
		return otherFirst ? other : b;
	}

	private LockBook locks() {
		LockBook b = book.get();
		return b == null || b.count() == 0 ? null : b;
	}

	private boolean locked(Block b) {
		LockBook locks = locks();
		if (locks == null || b == null) return false;
		try {
			BlockData data = b.getBlockData();
			if (!swings(data) && !(data instanceof Chest) && !(b.getState(false) instanceof Container)) return false;
			Block at = place(locks, b, data);
			return locks.locked(dim(at.getWorld()), at.getX(), at.getY(), at.getZ());
		} catch (RuntimeException e) {
			return false;
		}
	}

	private boolean locked(Inventory inv) {
		if (inv == null || locks() == null) return false;
		Location at = inv.getLocation();
		return at != null && at.getWorld() != null && locked(at.getBlock());
	}

	// ---------------------------------------------------------------- what the server tells

	@EventHandler(priority = EventPriority.LOW)
	public void used(PlayerInteractEvent e) {
		LockBook b = book.get();
		Block clicked = e.getClickedBlock();
		if (b == null || clicked == null || e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getPlayer().getGameMode() == GameMode.SPECTATOR) return;
		try {
			BlockData data = clicked.getBlockData();
			if (!lockable(clicked, data)) return;
			Block at = place(b, clicked, data);
			Player p = e.getPlayer();
			boolean arm = p.isSneaking() && e.getItem() != null && phone.test(e.getItem());
			String id = at.getType().getKey().toString();
			LockBook.Use use = b.use(p.getUniqueId().toString(), dim(at.getWorld()), at.getX(), at.getY(), at.getZ(), id, PaperPockets.words(id), swings(data), arm);
			if (use == LockBook.Use.STOP) {
				e.setUseInteractedBlock(Event.Result.DENY);
				e.setUseItemInHand(Event.Result.DENY);
				e.setCancelled(true);
			}
		} catch (RuntimeException ex) {
			// A lock that cannot be asked keeps nobody out.
		}
	}

	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void broken(BlockBreakEvent e) {
		LockBook b = locks();
		if (b == null) return;
		try {
			Block block = e.getBlock();
			Block at = place(b, block, block.getBlockData());
			if (!b.mayBreak(e.getPlayer().getUniqueId().toString(), dim(at.getWorld()), at.getX(), at.getY(), at.getZ())) e.setCancelled(true);
		} catch (RuntimeException ex) {
			// Then it breaks.
		}
	}

	private void spare(List<Block> blocks) {
		if (locks() != null) blocks.removeIf(this::locked);
	}

	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void blown(EntityExplodeEvent e) {
		spare(e.blockList());
	}

	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void blown(BlockExplodeEvent e) {
		spare(e.blockList());
	}

	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void burnt(BlockBurnEvent e) {
		if (locked(e.getBlock())) e.setCancelled(true);
	}

	/** Zombies at the door, endermen, the wither, a falling anvil: nothing of that changes a locked block. */
	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void changed(EntityChangeBlockEvent e) {
		if (!(e.getEntity() instanceof Player) && locked(e.getBlock())) e.setCancelled(true);
	}

	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void pushed(BlockPistonExtendEvent e) {
		if (locks() == null) return;
		for (Block b : e.getBlocks()) {
			if (locked(b)) {
				e.setCancelled(true);
				return;
			}
		}
	}

	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void pulled(BlockPistonRetractEvent e) {
		if (locks() == null) return;
		for (Block b : e.getBlocks()) {
			if (locked(b)) {
				e.setCancelled(true);
				return;
			}
		}
	}

	/** Hoppers, droppers and hopper minecarts: nothing goes into a locked block and nothing comes out. */
	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void moved(InventoryMoveItemEvent e) {
		if (locks() == null) return;
		if (locked(e.getSource()) || locked(e.getDestination())) e.setCancelled(true);
	}

	/** Redstone does not move a locked door. */
	@EventHandler(priority = EventPriority.LOW)
	public void powered(BlockRedstoneEvent e) {
		if (own || locks() == null) return;
		Block b = e.getBlock();
		if (swings(b.getBlockData()) && locked(b)) e.setNewCurrent(e.getOldCurrent());
	}
}
