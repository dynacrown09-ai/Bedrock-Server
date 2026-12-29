package com.dynacrown.pocketphone.preview;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.BankBook;

/**
 * Inventories for the pretend server: 36 places a player, as in the game. Money is the plain
 * emerald and the plain gold nugget, as there.
 */
final class FakePockets implements BankBook.Pockets {
	private static final int CARRIED = 36;

	private record Stack(String item, String title, String info, int count) {
	}

	private final Map<String, Stack[]> of = new HashMap<>();

	private Stack[] inv(String player) {
		return of.computeIfAbsent(player, k -> new Stack[CARRIED]);
	}

	private static String words(String id) {
		String path = id.substring(id.indexOf(':') + 1);
		StringBuilder sb = new StringBuilder();
		for (String part : path.split("_")) {
			if (part.isEmpty()) continue;
			if (sb.length() > 0) sb.append(' ');
			sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
		}
		return sb.toString();
	}

	/** Puts things into the first free place. */
	void put(String player, String item, int count, String info) {
		Stack[] inv = inv(player);
		for (int i = 0; i < CARRIED; i++) {
			if (inv[i] == null) {
				inv[i] = new Stack(item, words(item), info, count);
				return;
			}
		}
	}

	private static boolean plain(Stack s, String item) {
		return s != null && s.item.equals(item) && s.info.isEmpty();
	}

	@Override
	public int count(String player, String item) {
		int n = 0;
		for (Stack s : inv(player)) {
			if (plain(s, item)) n += s.count;
		}
		return n;
	}

	@Override
	public boolean take(String player, String item, int n) {
		if (n <= 0 || count(player, item) < n) return false;
		Stack[] inv = inv(player);
		int left = n;
		for (int i = 0; i < CARRIED && left > 0; i++) {
			if (!plain(inv[i], item)) continue;
			int k = Math.min(left, inv[i].count);
			inv[i] = inv[i].count == k ? null : new Stack(item, inv[i].title, "", inv[i].count - k);
			left -= k;
		}
		return true;
	}

	@Override
	public boolean give(String player, String item, int n) {
		if (n <= 0) return false;
		Stack[] inv = inv(player);
		for (int i = 0; i < CARRIED; i++) {
			if (plain(inv[i], item)) {
				inv[i] = new Stack(item, inv[i].title, "", inv[i].count + n);
				return true;
			}
		}
		put(player, item, n, "");
		return true;
	}

	@Override
	public List<Slot> list(String player) {
		List<Slot> out = new ArrayList<>();
		Stack[] inv = inv(player);
		for (int i = 0; i < CARRIED; i++) {
			if (inv[i] != null) out.add(new Slot(i, inv[i].item, inv[i].title, inv[i].count, inv[i].info));
		}
		return out;
	}

	@Override
	public Taken takeSlot(String player, int slot, String item, int n) {
		if (slot < 0 || slot >= CARRIED || n <= 0) return null;
		Stack[] inv = inv(player);
		Stack s = inv[slot];
		if (s == null || !s.item.equals(item) || s.count < n) return null;
		inv[slot] = s.count == n ? null : new Stack(s.item, s.title, s.info, s.count - n);
		return new Taken(s.item, s.title, n, s.item + "\n" + n + "\n" + s.info, s.info);
	}

	@Override
	public boolean giveBack(String player, String data) {
		String[] p = data.split("\n", 3);
		if (p.length < 3) return false;
		Stack[] inv = inv(player);
		for (int i = 0; i < CARRIED; i++) {
			if (inv[i] == null) {
				inv[i] = new Stack(p[0], words(p[0]), p[2], Integer.parseInt(p[1]));
				return true;
			}
		}
		return false;
	}
}
