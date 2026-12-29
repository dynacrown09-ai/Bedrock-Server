package com.dynacrown.pocketphone;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import com.dynacrown.pocketphone.core.BankBook;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The players' inventories, for DynaBank and the Shop.
 *
 * <p>Only the 36 places a player carries things in are looked at: not the armour worn, not the
 * other hand. A thing that goes into the shop is written down whole, with its enchantments, its
 * wear, its name and whatever it holds, the way the game itself saves it, so that the buyer gets
 * exactly what the seller gave.
 */
final class McPockets implements BankBook.Pockets {
	/** The places of an inventory that things are carried in. */
	private static final int CARRIED = 36;

	private final Function<String, ServerPlayer> players;

	McPockets(Function<String, ServerPlayer> players) {
		this.players = players;
	}

	private static String id(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private static Item item(String id) {
		Identifier key = Identifier.tryParse(id);
		if (key == null) return null;
		Item item = BuiltInRegistries.ITEM.getValue(key);
		return item == null || item == Items.AIR ? null : item;
	}

	/** Money is the plain item only: a renamed or otherwise special emerald stays what it is. */
	private static boolean plain(ItemStack stack, Item item) {
		return !stack.isEmpty() && stack.getItem() == item && stack.getComponentsPatch().isEmpty();
	}

	@Override
	public int count(String player, String itemId) {
		ServerPlayer p = players.apply(player);
		Item item = item(itemId);
		if (p == null || item == null) return 0;
		Inventory inv = p.getInventory();
		int n = 0;
		for (int i = 0; i < CARRIED && i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (plain(s, item)) n += s.getCount();
		}
		return n;
	}

	@Override
	public boolean take(String player, String itemId, int n) {
		if (n <= 0 || count(player, itemId) < n) return false;
		ServerPlayer p = players.apply(player);
		Item item = item(itemId);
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
	private static void hand(ServerPlayer p, ItemStack stack) {
		p.getInventory().add(stack);
		if (!stack.isEmpty()) p.spawnAtLocation(p.level(), stack);
	}

	@Override
	public boolean give(String player, String itemId, int n) {
		ServerPlayer p = players.apply(player);
		Item item = item(itemId);
		if (p == null || item == null || n <= 0) return false;
		int most = Math.max(1, item.getDefaultMaxStackSize());
		for (int left = n; left > 0; ) {
			int k = Math.min(left, most);
			hand(p, new ItemStack(item, k));
			left -= k;
		}
		return true;
	}

	@Override
	public List<Slot> list(String player) {
		List<Slot> out = new ArrayList<>();
		ServerPlayer p = players.apply(player);
		if (p == null) return out;
		Inventory inv = p.getInventory();
		for (int i = 0; i < CARRIED && i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.isEmpty() || s.getItem() == PocketPhone.PHONE) continue;
			out.add(new Slot(i, id(s), s.getHoverName().getString(), s.getCount(), info(p, s)));
		}
		return out;
	}

	@Override
	public Taken takeSlot(String player, int slot, String itemId, int n) {
		ServerPlayer p = players.apply(player);
		if (p == null || slot < 0 || slot >= CARRIED || n <= 0) return null;
		Inventory inv = p.getInventory();
		if (slot >= inv.getContainerSize()) return null;
		ItemStack s = inv.getItem(slot);
		if (s.isEmpty() || s.getItem() == PocketPhone.PHONE || s.getCount() < n || !id(s).equals(itemId)) return null;
		ItemStack part = s.copyWithCount(n);
		String data = write(p, part);
		// What cannot be written down cannot be given to a buyer later: it stays where it is.
		if (data == null) return null;
		Taken taken = new Taken(itemId, part.getHoverName().getString(), n, data, info(p, part));
		inv.removeItem(slot, n);
		inv.setChanged();
		return taken;
	}

	@Override
	public boolean giveBack(String player, String data) {
		ServerPlayer p = players.apply(player);
		if (p == null) return false;
		ItemStack stack = read(p, data);
		if (stack == null || stack.isEmpty()) return false;
		hand(p, stack);
		return true;
	}

	// ---------------------------------------------------------------- writing a thing down

	/** A stack as the game saves it, packed into letters; null when it cannot be written. */
	private static String write(ServerPlayer p, ItemStack stack) {
		try {
			Tag tag = ItemStack.CODEC.encodeStart(p.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack).result().orElse(null);
			if (!(tag instanceof CompoundTag compound)) return null;
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			NbtIo.writeCompressed(compound, bytes);
			return Base64.getEncoder().encodeToString(bytes.toByteArray());
		} catch (Exception e) {
			PocketPhone.LOGGER.warn("A thing for the shop could not be written down: {}", e.toString());
			return null;
		}
	}

	private static ItemStack read(ServerPlayer p, String data) {
		try {
			CompoundTag tag = NbtIo.readCompressed(new ByteArrayInputStream(Base64.getDecoder().decode(data)), NbtAccounter.unlimitedHeap());
			return ItemStack.CODEC.parse(p.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(null);
		} catch (Exception e) {
			PocketPhone.LOGGER.warn("A thing from the shop could not be read: {}", e.toString());
			return null;
		}
	}

	// ---------------------------------------------------------------- what a buyer should know

	private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

	/** "minecraft:fire_aspect" becomes "Fire Aspect". */
	static String words(String id) {
		int colon = id.indexOf(':');
		String path = colon >= 0 ? id.substring(colon + 1) : id;
		StringBuilder sb = new StringBuilder();
		for (String part : path.split("[_/.]")) {
			if (part.isEmpty()) continue;
			if (sb.length() > 0) sb.append(' ');
			sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return sb.toString();
	}

	/** Enchantments, what a potion is, how worn a tool is: read from the way the game writes the thing down. */
	private static String info(ServerPlayer p, ItemStack stack) {
		List<String> parts = new ArrayList<>();
		try {
			JsonElement json = ItemStack.CODEC.encodeStart(p.registryAccess().createSerializationContext(JsonOps.INSTANCE), stack).result().orElse(null);
			JsonObject components = json != null && json.isJsonObject() && json.getAsJsonObject().get("components") instanceof JsonObject o ? o : null;
			if (components != null) {
				for (String key : new String[] {"minecraft:enchantments", "minecraft:stored_enchantments"}) {
					if (!(components.get(key) instanceof JsonObject all)) continue;
					JsonObject levels = all.get("levels") instanceof JsonObject inner ? inner : all;
					for (Map.Entry<String, JsonElement> e : levels.entrySet()) {
						if (!e.getValue().isJsonPrimitive() || !e.getValue().getAsJsonPrimitive().isNumber()) continue;
						int level = e.getValue().getAsInt();
						parts.add(words(e.getKey()) + (level > 1 && level < ROMAN.length ? " " + ROMAN[level] : level >= ROMAN.length ? " " + level : ""));
					}
				}
				if (components.get("minecraft:potion_contents") instanceof JsonObject potion && potion.get("potion") != null && potion.get("potion").isJsonPrimitive()) {
					parts.add(words(potion.get("potion").getAsString()));
				}
				if (components.get("minecraft:container") instanceof com.google.gson.JsonArray inside && inside.size() > 0) {
					parts.add("Holds " + inside.size() + (inside.size() == 1 ? " stack" : " stacks"));
				}
			}
		} catch (Exception e) {
			// Then the buyer reads less; the thing itself is not touched by this.
		}
		if (stack.isDamaged() && stack.getMaxDamage() > 0) {
			parts.add((stack.getMaxDamage() - stack.getDamageValue()) + " of " + stack.getMaxDamage() + " uses left");
		}
		return String.join(", ", parts);
	}
}
