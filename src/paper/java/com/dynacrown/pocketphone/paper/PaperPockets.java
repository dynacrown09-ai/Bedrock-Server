package com.dynacrown.pocketphone.paper;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import com.dynacrown.pocketphone.core.BankBook;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;

/**
 * The players' inventories, for DynaBank and the Shop, on a Paper server. What {@code McPockets}
 * is on a Fabric server: only the 36 places a player carries things in, and a thing for the shop
 * is written down whole, the way the server itself saves it.
 */
final class PaperPockets implements BankBook.Pockets {
	private static final int CARRIED = 36;
	private static final String[] ROMAN = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

	/** Tells the phone a server hands out from anything else. */
	private final Predicate<ItemStack> phone;

	PaperPockets(Predicate<ItemStack> phone) {
		this.phone = phone;
	}

	private static Player player(String id) {
		try {
			return Bukkit.getPlayer(UUID.fromString(id));
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static String id(ItemStack stack) {
		return stack.getType().getKey().toString();
	}

	private static Material item(String id) {
		NamespacedKey key = id == null ? null : NamespacedKey.fromString(id);
		if (key == null) return null;
		Material m = Material.matchMaterial(key.toString());
		return m == null || m.isAir() || !m.isItem() ? null : m;
	}

	private static boolean empty(ItemStack s) {
		return s == null || s.getType().isAir() || s.getAmount() <= 0;
	}

	/** Money is the plain item only: a renamed or otherwise special emerald stays what it is. */
	private static boolean plain(ItemStack s, Material item) {
		return !empty(s) && s.getType() == item && !s.hasItemMeta();
	}

	@Override
	public int count(String player, String itemId) {
		Player p = player(player);
		Material item = item(itemId);
		if (p == null || item == null) return 0;
		PlayerInventory inv = p.getInventory();
		int n = 0;
		for (int i = 0; i < CARRIED; i++) {
			ItemStack s = inv.getItem(i);
			if (plain(s, item)) n += s.getAmount();
		}
		return n;
	}

	@Override
	public boolean take(String player, String itemId, int n) {
		if (n <= 0 || count(player, itemId) < n) return false;
		Player p = player(player);
		Material item = item(itemId);
		PlayerInventory inv = p.getInventory();
		int left = n;
		for (int i = 0; i < CARRIED && left > 0; i++) {
			ItemStack s = inv.getItem(i);
			if (!plain(s, item)) continue;
			int k = Math.min(left, s.getAmount());
			if (k == s.getAmount()) {
				inv.setItem(i, null);
			} else {
				s.setAmount(s.getAmount() - k);
				inv.setItem(i, s);
			}
			left -= k;
		}
		return left == 0;
	}

	/** Into the inventory; what does not fit is laid at the player's feet. */
	private static void hand(Player p, ItemStack stack) {
		Map<Integer, ItemStack> over = p.getInventory().addItem(stack);
		for (ItemStack rest : over.values()) {
			if (!empty(rest)) p.getWorld().dropItem(p.getLocation(), rest);
		}
	}

	@Override
	public boolean give(String player, String itemId, int n) {
		Player p = player(player);
		Material item = item(itemId);
		if (p == null || item == null || n <= 0) return false;
		int most = Math.max(1, item.getMaxStackSize());
		for (int left = n; left > 0;) {
			int k = Math.min(left, most);
			hand(p, new ItemStack(item, k));
			left -= k;
		}
		return true;
	}

	@Override
	public List<Slot> list(String player) {
		List<Slot> out = new ArrayList<>();
		Player p = player(player);
		if (p == null) return out;
		PlayerInventory inv = p.getInventory();
		for (int i = 0; i < CARRIED; i++) {
			ItemStack s = inv.getItem(i);
			if (empty(s) || phone.test(s)) continue;
			out.add(new Slot(i, id(s), title(s), s.getAmount(), info(s)));
		}
		return out;
	}

	@Override
	public Taken takeSlot(String player, int slot, String itemId, int n) {
		Player p = player(player);
		if (p == null || slot < 0 || slot >= CARRIED || n <= 0) return null;
		PlayerInventory inv = p.getInventory();
		ItemStack s = inv.getItem(slot);
		if (empty(s) || phone.test(s) || s.getAmount() < n || !id(s).equals(itemId)) return null;
		ItemStack part = s.clone();
		part.setAmount(n);
		String data;
		try {
			data = Base64.getEncoder().encodeToString(part.serializeAsBytes());
		} catch (RuntimeException e) {
			// What cannot be written down cannot be given to a buyer later: it stays where it is.
			return null;
		}
		Taken taken = new Taken(itemId, title(part), n, data, info(part));
		if (s.getAmount() == n) {
			inv.setItem(slot, null);
		} else {
			s.setAmount(s.getAmount() - n);
			inv.setItem(slot, s);
		}
		return taken;
	}

	@Override
	public boolean giveBack(String player, String data) {
		Player p = player(player);
		if (p == null || data == null) return false;
		ItemStack stack;
		try {
			stack = ItemStack.deserializeBytes(Base64.getDecoder().decode(data));
		} catch (RuntimeException e) {
			return false;
		}
		if (empty(stack)) return false;
		hand(p, stack);
		return true;
	}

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

	/** The colours and styles a name may carry are not for the phone's list. */
	private static String bare(String text) {
		return text == null ? "" : text.replaceAll("\u00a7.", "").trim();
	}

	/** What the thing is called: the name a player gave it, else the name it came with, else its kind. */
	private static String title(ItemStack s) {
		try {
			ItemMeta meta = s.hasItemMeta() ? s.getItemMeta() : null;
			if (meta != null && meta.hasDisplayName() && !bare(meta.getDisplayName()).isEmpty()) return bare(meta.getDisplayName());
			if (meta != null && meta.hasItemName() && !bare(meta.getItemName()).isEmpty()) return bare(meta.getItemName());
		} catch (RuntimeException e) {
			// Then it goes by its kind.
		}
		return words(id(s));
	}

	private static void enchantments(Map<Enchantment, Integer> all, List<String> parts) {
		for (Map.Entry<Enchantment, Integer> e : all.entrySet()) {
			int level = e.getValue();
			parts.add(words(e.getKey().getKey().toString()) + (level > 1 && level < ROMAN.length ? " " + ROMAN[level] : level >= ROMAN.length ? " " + level : ""));
		}
	}

	/** Enchantments, what a potion is, how worn a tool is. */
	private static String info(ItemStack s) {
		List<String> parts = new ArrayList<>();
		try {
			ItemMeta meta = s.hasItemMeta() ? s.getItemMeta() : null;
			if (meta != null) {
				enchantments(meta.getEnchants(), parts);
				if (meta instanceof EnchantmentStorageMeta stored) enchantments(stored.getStoredEnchants(), parts);
				if (meta instanceof PotionMeta potion && potion.getBasePotionType() != null) parts.add(words(potion.getBasePotionType().getKey().toString()));
				int most = s.getType().getMaxDurability();
				if (meta instanceof Damageable worn && worn.hasDamage() && most > 0) parts.add((most - worn.getDamage()) + " of " + most + " uses left");
			}
		} catch (RuntimeException e) {
			// Then the buyer reads less; the thing itself is not touched by this.
		}
		return String.join(", ", parts);
	}
}
