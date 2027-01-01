package com.dynacrown.dynalaptop;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.dynalaptop.core.Bank;
import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.core.Place;
import com.dynacrown.dynalaptop.core.Print;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/**
 * What the laptops do to the world itself: a printer gives out a book or a map, a switch gives
 * its signal, a speaker sounds a note, the chests are looked through, diamonds go in and out of
 * the bank. Every method here is called on the server's own thread.
 */
final class McGear {
	/** The slots somebody carries things in: the hotbar and the rest of the inventory, not the armour. */
	private static final int CARRIED = 36;
	private static boolean adminsLooked;
	private static Method isOp, isOwner, nameAndId;

	private McGear() {
	}

	// ------------------------------------------------------------------ the printer

	/** Takes the sheet of paper a print costs; somebody in Creative pays nothing. Null when paid, else why not. */
	private static String pay(ServerPlayer p) {
		if (p.hasInfiniteMaterials()) return null;
		Inventory inv = p.getInventory();
		for (int i = 0; i < CARRIED && i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (!s.isEmpty() && s.getItem() == Items.PAPER) {
				inv.removeItem(i, 1);
				inv.setChanged();
				return null;
			}
		}
		return "A print costs a sheet of paper, and you carry none.";
	}

	private static void out(ServerLevel level, BlockPos pos, ItemStack stack) {
		Block.popResource(level, pos, stack);
		level.playSound(null, pos, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 1.0f, 1.0f);
	}

	static String printBook(ServerPlayer p, ServerLevel level, BlockPos pos, String title, List<String> pages) {
		if (!level.isLoaded(pos) || !(level.getBlockState(pos).getBlock() instanceof GearBlock)) return "The printer is not there any more.";
		String problem = pay(p);
		if (problem != null) return problem;
		List<Filterable<Component>> sheets = new ArrayList<>();
		for (String page : pages) sheets.add(Filterable.passThrough(Component.literal(page)));
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title.length() > 32 ? title.substring(0, 32) : title), p.getScoreboardName(), 0, sheets, true));
		out(level, pos, book);
		return null;
	}

	static String printMap(ServerPlayer p, ServerLevel level, BlockPos pos, String title, byte[] colours) {
		if (!level.isLoaded(pos) || !(level.getBlockState(pos).getBlock() instanceof GearBlock)) return "The printer is not there any more.";
		if (colours == null || colours.length != Print.MAP * Print.MAP) return "That cannot be printed.";
		String problem = pay(p);
		if (problem != null) return problem;
		// A map of its own, locked: the game never draws the land over it.
		MapItemSavedData locked = MapItemSavedData.createFresh(0, 0, (byte) 0, false, false, level.dimension()).locked();
		for (int z = 0; z < Print.MAP; z++) for (int x = 0; x < Print.MAP; x++) locked.setColor(x, z, colours[x + z * Print.MAP]);
		MapId id = level.getFreeMapId();
		level.setMapData(id, locked);
		ItemStack map = new ItemStack(Items.FILLED_MAP);
		map.set(DataComponents.MAP_ID, id);
		map.set(DataComponents.CUSTOM_NAME, Component.literal(title));
		out(level, pos, map);
		return null;
	}

	// ------------------------------------------------------------------ the switch and the speaker

	static void power(ServerLevel level, BlockPos pos, boolean on) {
		if (!level.isLoaded(pos)) return;
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof SwitchBlock) || state.getValue(SwitchBlock.POWERED) == on) return;
		level.setBlock(pos, state.setValue(SwitchBlock.POWERED, on), 3);
		level.playSound(null, pos, SoundEvents.LEVER_CLICK, SoundSource.BLOCKS, 0.3f, on ? 0.6f : 0.5f);
	}

	static void note(ServerLevel level, BlockPos pos, int note) {
		if (!level.isLoaded(pos)) return;
		int n = Math.max(0, Math.min(24, note));
		level.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.NOTE_BLOCK_HARP, SoundSource.RECORDS, 3.0f, NoteBlock.getPitchFromNote(n));
		level.sendParticles(ParticleTypes.NOTE, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 0, n / 24.0, 0.0, 0.0, 1.0);
	}

	static void glow(ServerLevel level, BlockPos pos) {
		if (level.isLoaded(pos)) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 10, 0.4, 0.4, 0.4, 0.0);
	}

	// ------------------------------------------------------------------ the chests

	/** The chests, barrels and the like around that place, in the parts of the world that are loaded. One whose loot has not been made yet is left alone. */
	static List<Desks.Box> boxes(ServerLevel level, String world, Place centre, int range) {
		List<Desks.Box> out = new ArrayList<>();
		for (int cx = (centre.x() - range) >> 4; cx <= (centre.x() + range) >> 4; cx++) {
			for (int cz = (centre.z() - range) >> 4; cz <= (centre.z() + range) >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) continue;
				for (BlockEntity be : new ArrayList<>(chunk.getBlockEntities().values())) {
					if (!(be instanceof RandomizableContainerBlockEntity box) || box.getLootTable() != null) continue;
					BlockPos pos = be.getBlockPos();
					Place place = new Place(world, pos.getX(), pos.getY(), pos.getZ());
					if (place.distance(centre) > range) continue;
					Map<String, Integer> items = new LinkedHashMap<>();
					for (int i = 0; i < box.getContainerSize(); i++) {
						ItemStack s = box.getItem(i);
						if (!s.isEmpty()) items.merge(s.getHoverName().getString(), s.getCount(), Integer::sum);
					}
					out.add(new Desks.Box(place, be.getBlockState().getBlock().getName().getString(), items));
					if (out.size() >= 400) return out;
				}
			}
		}
		return out;
	}

	// ------------------------------------------------------------------ the sky

	/** The game's clock has had more than one name: it is asked for by the name it has here. Below zero where it has none. */
	static long clock(Level level) {
		for (String name : new String[] {"getDefaultClockTime", "getDayTime"}) {
			try {
				return ((Number) level.getClass().getMethod(name).invoke(level)).longValue();
			} catch (ReflectiveOperationException | RuntimeException e) {
				// The next name.
			}
		}
		return -1;
	}

	private static long number(Object on, String method) {
		try {
			return ((Number) on.getClass().getMethod(method).invoke(on)).longValue();
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1;
		}
	}

	/** The time, the weather, and what the game has planned for the weather; see {@link Desks.Out#sky}. */
	static long[] sky(ServerPlayer p) {
		Level level = p.level();
		long time = clock(level);
		if (time < 0) return null;
		long clear = -1, rain = -1, thunder = -1;
		try {
			// Where the game keeps its plan for the weather has moved between versions: it is looked up by name.
			Object weather = level.getClass().getMethod("getWeatherData").invoke(level);
			clear = number(weather, "getClearWeatherTime");
			rain = number(weather, "getRainTime");
			thunder = number(weather, "getThunderTime");
		} catch (ReflectiveOperationException | RuntimeException e) {
			// This version does not say: the Radar shows the weather of now only.
		}
		return new long[] {time, level.isThundering() ? 2 : level.isRaining() ? 1 : 0, clear, rain, thunder};
	}

	// ------------------------------------------------------------------ diamonds and emeralds

	private static Item item(String name) {
		return Bank.DIAMOND.equals(name) ? Items.DIAMOND : Bank.EMERALD.equals(name) ? Items.EMERALD : null;
	}

	/** Money is the plain thing only: a diamond with a name of its own stays what it is. */
	private static boolean plain(ItemStack stack, Item item) {
		return !stack.isEmpty() && stack.getItem() == item && stack.getComponentsPatch().isEmpty();
	}

	static int carried(ServerPlayer p, String name) {
		Item item = item(name);
		if (item == null) return 0;
		Inventory inv = p.getInventory();
		int n = 0;
		for (int i = 0; i < CARRIED && i < inv.getContainerSize(); i++) if (plain(inv.getItem(i), item)) n += inv.getItem(i).getCount();
		return n;
	}

	static boolean take(ServerPlayer p, String name, int n) {
		Item item = item(name);
		if (item == null || n <= 0 || carried(p, name) < n) return false;
		Inventory inv = p.getInventory();
		int left = n;
		for (int i = 0; i < CARRIED && i < inv.getContainerSize() && left > 0; i++) {
			ItemStack s = inv.getItem(i);
			if (!plain(s, item)) continue;
			int k = Math.min(left, s.getCount());
			inv.removeItem(i, k);
			left -= k;
		}
		inv.setChanged();
		return left == 0;
	}

	/** Into the inventory; what does not fit is laid at the player's feet. */
	static void give(ServerPlayer p, String name, int n) {
		Item item = item(name);
		if (item == null) return;
		int most = Math.max(1, item.getDefaultMaxStackSize());
		for (int left = n; left > 0; ) {
			int k = Math.min(left, most);
			ItemStack stack = new ItemStack(item, k);
			p.getInventory().add(stack);
			if (!stack.isEmpty()) p.spawnAtLocation(p.level(), stack);
			left -= k;
		}
	}

	// ------------------------------------------------------------------ the operators

	private static boolean asks(Method m, Object on, ServerPlayer player) {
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

	/**
	 * Whether that player is an operator of the server, or the owner of a world of their own. The
	 * game has renamed what it asks this with between versions, so it is looked up by name; where
	 * nothing fits, nobody is an operator.
	 */
	static boolean admin(MinecraftServer server, ServerPlayer player) {
		try {
			Object list = server.getPlayerList();
			if (!adminsLooked) {
				adminsLooked = true;
				for (Method m : list.getClass().getMethods()) if (m.getName().equals("isOp") && m.getParameterCount() == 1 && m.getReturnType() == boolean.class) isOp = m;
				for (Method m : server.getClass().getMethods()) if (m.getName().equals("isSingleplayerOwner") && m.getParameterCount() == 1 && m.getReturnType() == boolean.class) isOwner = m;
				for (Method m : ServerPlayer.class.getMethods()) if (m.getName().equals("nameAndId") && m.getParameterCount() == 0) nameAndId = m;
				if (isOp == null && isOwner == null) DynaLaptop.LOGGER.warn("This version of the game does not say who its operators are: nobody publishes news on the laptops");
			}
			return asks(isOp, list, player) || asks(isOwner, server, player);
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	// ------------------------------------------------------------------ the USB drive

	/** The drive that player holds, in the hand they use first; null when they hold none. */
	private static ItemStack drive(ServerPlayer p) {
		if (p.getMainHandItem().getItem() == DynaLaptop.USB_DRIVE) return p.getMainHandItem();
		if (p.getOffhandItem().getItem() == DynaLaptop.USB_DRIVE) return p.getOffhandItem();
		return null;
	}

	static List<String> usb(ServerPlayer p) {
		ItemStack drive = drive(p);
		if (drive == null) return null;
		List<String> out = new ArrayList<>();
		CustomData data = drive.get(DataComponents.CUSTOM_DATA);
		if (data == null) return out;
		CompoundTag tag = data.copyTag();
		int n = Math.max(0, Math.min(64, tag.getIntOr("dynalaptop_files", 0)));
		for (int i = 0; i < n; i++) {
			String line = tag.getStringOr("dynalaptop_file" + i, "");
			if (!line.isEmpty()) out.add(line);
		}
		return out;
	}

	/** Each file is a text of its own on the drive: one long text for all would be more than the game lets an item carry. */
	static boolean usb(ServerPlayer p, List<String> lines, List<String> names) {
		ItemStack drive = drive(p);
		if (drive == null) return false;
		CompoundTag tag = new CompoundTag();
		tag.putInt("dynalaptop_files", lines.size());
		for (int i = 0; i < lines.size(); i++) tag.putString("dynalaptop_file" + i, lines.get(i));
		drive.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		List<Component> lore = new ArrayList<>();
		if (names.isEmpty()) lore.add(Component.literal("Empty"));
		for (String name : names) lore.add(Component.literal(name));
		drive.set(DataComponents.LORE, new ItemLore(lore));
		p.getInventory().setChanged();
		return true;
	}
}
