package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Bank;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.ItemIcon;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * The Shop: putting something on sale. First the thing is chosen from the inventory, then how
 * many of it and what the lot costs: dollars, coins, or both.
 */
public final class ShopSellApp extends MoneyApp {
	private static final int CELL = 23, COLS = 5;

	private final Scroller scroll = new Scroller();
	private Bank.Slot slot;
	private long count = 1;
	private long dollars;
	private long coins;
	/** The box the pad types into: 0 how many, 1 dollars, 2 coins. */
	private int box = 1;
	private int askedAt = -1;
	private int refusedAt;
	private int ticks;

	@Override
	public String title() {
		return slot == null ? "Sell what?" : "Set the price";
	}

	@Override
	public String usageName() {
		return ShopApp.NAME;
	}

	@Override
	public void opened() {
		if (phone.host.serverHasMod()) phone.bank.askCarried();
	}

	public Bank.Slot chosen() {
		return slot;
	}

	public void choose(Bank.Slot s) {
		slot = s;
		count = s == null ? 1 : s.count();
		dollars = coins = 0;
		box = 1;
	}

	public void price(long n, long d, long c) {
		if (slot == null) return;
		count = Math.max(1, Math.min(slot.count(), n));
		dollars = Math.max(0, Math.min(Protocol.PRICE_MAX, d));
		coins = Math.max(0, Math.min(Protocol.PRICE_MAX, c));
	}

	private void digit(int n) {
		if (slot == null) return;
		if (box == 0) count = Math.max(1, add(count == 1 && n > 1 && slot.count() < 10 ? 0 : count, n, slot.count()));
		else if (box == 1) dollars = add(dollars, n, Protocol.PRICE_MAX);
		else coins = add(coins, n, Protocol.PRICE_MAX);
	}

	private void erase() {
		if (box == 0) count = Math.max(1, count / 10);
		else if (box == 1) dollars /= 10;
		else coins /= 10;
	}

	private void clear() {
		if (box == 0) count = 1;
		else if (box == 1) dollars = 0;
		else coins = 0;
	}

	public void confirm() {
		if (slot == null || askedAt >= 0) return;
		if (dollars <= 0 && coins <= 0) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Set a price first");
			return;
		}
		askedAt = phone.bank.done();
		refusedAt = phone.bank.refused();
		phone.bank.sell(slot, (int) count, dollars, coins);
	}

	@Override
	public void tick() {
		// The inventory changes while the list is looked at: ask again every two seconds.
		if (slot == null && ++ticks % 40 == 0 && phone.host.serverHasMod()) phone.bank.askCarried();
		if (askedAt < 0) return;
		if (phone.bank.done() != askedAt) {
			askedAt = -1;
			phone.pop();
		} else if (phone.bank.refused() != refusedAt) {
			askedAt = -1;
			// What the server refused may be gone from the inventory: show it afresh.
			phone.bank.askCarried();
		}
	}

	@Override
	public boolean back() {
		if (slot == null) return false;
		slot = null;
		phone.bank.askCarried();
		return true;
	}

	@Override
	public boolean typed(String s) {
		if (slot == null) return false;
		boolean any = false;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= '0' && c <= '9') {
				digit(c - '0');
				any = true;
			}
		}
		return any;
	}

	@Override
	public boolean key(Key k) {
		if (slot == null) return false;
		switch (k) {
			case BACKSPACE -> erase();
			case DELETE -> clear();
			case TAB, RIGHT -> box = (box + 1) % 3;
			case LEFT -> box = (box + 2) % 3;
			case ENTER -> confirm();
			default -> {
				return false;
			}
		}
		return true;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!ready(g)) return;
		if (slot == null) pick(g, mx, my);
		else price(g, mx, my);
	}

	private void pick(Gfx g, int mx, int my) {
		if (!phone.bank.slotsKnown()) {
			empty(g, "hourglass", "Looking into your inventory..", null);
			return;
		}
		List<Bank.Slot> slots = phone.bank.slots();
		if (slots.isEmpty()) {
			empty(g, "x", "Nothing to sell", "Your inventory is empty. Emeralds and gold nuggets are money: pay them in at DynaBank.");
			return;
		}
		int top = Phone.TOP, h = Phone.BOTTOM - top;
		scroll.view(top, h);
		int rows = (slots.size() + COLS - 1) / COLS;
		scroll.content(15 + rows * CELL + 4);
		clip(g, 0, top, Phone.W, h);
		int y = top + 4 - scroll.off;
		g.text("YOUR INVENTORY", 8, y, Theme.DIM);
		y += 11;
		int x0 = (Phone.W - COLS * CELL + 1) / 2;
		Bank.Slot hover = null;
		for (int i = 0; i < slots.size(); i++) {
			Bank.Slot s = slots.get(i);
			int x = x0 + (i % COLS) * CELL, cy = y + (i / COLS) * CELL;
			if (cy + CELL < top || cy > top + h) continue;
			boolean hot = over(mx, my, x, cy, CELL - 1, CELL - 1);
			if (hot) hover = s;
			Draw.round(g, x, cy, CELL - 1, CELL - 1, 4, hot ? Theme.CARD_HI : Theme.CARD);
			ItemIcon.draw(g, s.item(), x + 3, cy + 3, 16);
			if (s.count() > 1) {
				String n = String.valueOf(s.count());
				g.text(n, x + CELL - 2 - g.textWidth(n), cy + CELL - 10, Theme.WHITE);
			}
			hit(x, cy, CELL - 1, CELL - 1, () -> {
				phone.click();
				choose(s);
			});
		}
		unclip(g);
		scroll.bar(g, Phone.W);
		if (hover != null) {
			// What the pointer is on, said in words at the bottom.
			g.fill(0, Phone.BOTTOM - 13, Phone.W, 13, 0xE0101216);
			Draw.textC(g, Draw.fit(g, hover.title(), Phone.W - 10), Phone.W / 2, Phone.BOTTOM - 10, Theme.TEXT);
		}
	}

	private void price(Gfx g, int mx, int my) {
		int y = Phone.TOP + 4;
		Draw.round(g, 5, y, Phone.W - 10, 22, 6, Theme.CARD);
		ItemIcon.draw(g, slot.item(), 8, y + 3, 16);
		g.text(Draw.fit(g, slot.title(), Phone.W - 40), 28, y + 3, Theme.TEXT);
		g.text(slot.count() > 1 ? "you have " + slot.count() : "you have one", 28, y + 12, Theme.SUB);
		y += 27;

		int bw = (Phone.W - 10 - 2 * 3) / 3;
		box(g, mx, my, 5, y, bw, 34, ' ', "COUNT", count, null, box == 0, () -> box = 0);
		box(g, mx, my, 5 + bw + 3, y, bw, 34, 'd', "$", dollars, null, box == 1, () -> box = 1);
		box(g, mx, my, 5 + 2 * (bw + 3), y, bw, 34, 'c', "c", coins, null, box == 2, () -> box = 2);
		y += 39;

		pad(g, mx, my, y, this::digit, this::erase, this::clear);
		y += PAD_H + 5;

		boolean any = dollars > 0 || coins > 0;
		String what = (count > 1 ? count + " " : "") + slot.title();
		Draw.textC(g, Draw.fit(g, any ? what + " for " + Bank.price(dollars, coins) : "The price is for the whole lot.", Phone.W - 10), Phone.W / 2, y, any ? Theme.TEXT : Theme.DIM);
		y += 11;
		button(g, mx, my, 5, y, Phone.W - 10, 18, askedAt >= 0 ? "One moment.." : "Put on sale", any ? accent() : Theme.CARD, any ? Theme.WHITE : Theme.DIM, this::confirm);
	}

	@Override
	public void scroll(int x, int y, double amount) {
		if (slot == null) scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		if (slot == null) scroll.drag(dy);
	}
}
