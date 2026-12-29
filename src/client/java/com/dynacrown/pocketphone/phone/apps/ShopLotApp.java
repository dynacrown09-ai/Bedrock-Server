package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Bank;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.ItemIcon;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** The Shop: one thing on sale, with its price and the button that buys it (or, for one's own, takes it back). */
public final class ShopLotApp extends MoneyApp {
	private final long id;
	/** The offer as it was last seen, so that the page stays readable in the moment it is sold. */
	private Bank.Lot last;
	private int askedAt = -1;
	private int refusedAt;

	public ShopLotApp(long id) {
		this.id = id;
	}

	@Override
	public String title() {
		return "Offer";
	}

	@Override
	public String usageName() {
		return ShopApp.NAME;
	}

	public boolean mine() {
		Bank.Lot l = phone.bank.lot(id);
		return l != null && l.seller().equals(phone.host.playerId());
	}

	/** Buys the thing, or takes one's own offer back. */
	public void confirm() {
		Bank.Lot l = phone.bank.lot(id);
		if (l == null || askedAt >= 0) return;
		askedAt = phone.bank.done();
		refusedAt = phone.bank.refused();
		if (mine()) phone.bank.takeBack(id);
		else phone.bank.buy(id);
	}

	@Override
	public void tick() {
		if (askedAt < 0) return;
		if (phone.bank.done() != askedAt) {
			askedAt = -1;
			phone.pop();
		} else if (phone.bank.refused() != refusedAt) {
			askedAt = -1;
		}
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER) {
			confirm();
			return true;
		}
		return false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!ready(g)) return;
		Bank.Lot l = phone.bank.lot(id);
		if (l != null) last = l;
		if (last == null) {
			empty(g, "x", "This offer is gone", "Somebody bought it, or the seller took it back.");
			return;
		}
		Bank.Lot shown = last;
		boolean gone = l == null;
		boolean mine = shown.seller().equals(phone.host.playerId());
		int y = Phone.TOP + 5;

		Draw.round(g, 5, y, Phone.W - 10, 44, 7, Theme.CARD);
		ItemIcon.draw(g, shown.item(), 11, y + 6, 32);
		String title = shown.title();
		int ty = y + 7;
		var lines = Draw.wrap(g, title, Phone.W - 60);
		for (int i = 0; i < Math.min(2, lines.size()); i++) {
			g.text(lines.get(i), 49, ty, Theme.TEXT);
			ty += 10;
		}
		g.text(shown.count() > 1 ? shown.count() + " of them" : "one", 49, ty + 1, Theme.SUB);
		y += 49;

		// What the game says about it: enchantments, what a box holds, how worn it is.
		if (!shown.info().isEmpty()) {
			int shownLines = 0;
			for (String part : shown.info().split("\n")) {
				for (String line : Draw.wrap(g, part, Phone.W - 16)) {
					if (shownLines >= 4) break;
					g.text(line, 8, y, Theme.SUB);
					y += 10;
					shownLines++;
				}
			}
			y += 3;
		}

		Draw.round(g, 5, y, Phone.W - 10, 39, 6, Theme.CARD);
		g.text("Seller", 11, y + 5, Theme.SUB);
		Draw.textR(g, Draw.fit(g, mine ? "you" : shown.sellerName(), 70), Phone.W - 11, y + 5, Theme.TEXT);
		g.text("Price", 11, y + 16, Theme.SUB);
		ItemIcon.price(g, shown.d(), shown.c(), Phone.W - 11, y + 16, Theme.TEXT);
		boolean can = phone.bank.canPay(shown.d(), shown.c());
		g.text("You have", 11, y + 27, Theme.SUB);
		both(g, phone.bank.dollars(), phone.bank.coins(), Phone.W - 11, y + 27, mine || can ? Theme.TEXT : Theme.RED);
		y += 44;

		if (gone) {
			Draw.textC(g, "This offer is gone.", Phone.W / 2, y + 4, Theme.SUB);
		} else if (mine) {
			button(g, mx, my, 5, y, Phone.W - 10, 18, askedAt >= 0 ? "One moment.." : "Take back", Theme.RED, Theme.WHITE, this::confirm);
			Draw.textC(g, "It returns to your inventory.", Phone.W / 2, y + 23, Theme.DIM);
		} else if (can) {
			button(g, mx, my, 5, y, Phone.W - 10, 18, askedAt >= 0 ? "One moment.." : "Buy for " + Bank.price(shown.d(), shown.c()), accent(), Theme.WHITE, this::confirm);
			Draw.textC(g, "Paid from your account.", Phone.W / 2, y + 23, Theme.DIM);
		} else {
			button(g, mx, my, 5, y, Phone.W - 10, 18, "Open DynaBank", Theme.CARD_HI, Theme.TEXT, () -> phone.launch(new BankApp()));
			Draw.textC(g, "Not enough money.", Phone.W / 2, y + 23, Theme.RED);
		}
	}
}
