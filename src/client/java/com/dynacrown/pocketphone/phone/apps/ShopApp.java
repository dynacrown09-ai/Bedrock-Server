package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.phone.Bank;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.ItemIcon;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * The Shop: things from the game that players have put on sale. Buying pays from the DynaBank
 * account; the seller's account gets the money, the buyer's inventory the thing.
 */
public final class ShopApp extends MoneyApp {
	public static final String NAME = "Shop";
	private static final String[] TABS = {"Buy", "My offers"};
	private static final int ROW = 27;

	private final Scroller[] scroll = {new Scroller(), new Scroller()};
	private int tab;

	@Override
	public String title() {
		return NAME;
	}

	@Override
	public String action() {
		return "plus";
	}

	@Override
	public void onAction() {
		sell();
	}

	public void sell() {
		phone.launch(new ShopSellApp());
	}

	public void showTab(int t) {
		tab = t == 1 ? 1 : 0;
	}

	@Override
	public void opened() {
		if (!phone.host.serverHasMod()) return;
		phone.bank.syncShop();
		phone.bank.sync();
	}

	/** What the chosen page lists: everybody else's offers, or one's own. */
	public List<Bank.Lot> shown() {
		List<Bank.Lot> out = new ArrayList<>();
		String me = phone.host.playerId();
		for (Bank.Lot l : phone.bank.lots()) {
			if (l.seller().equals(me) == (tab == 1)) out.add(l);
		}
		return out;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!ready(g)) return;
		int y = Phone.TOP + 4;
		int tw = (Phone.W - 10 - 4) / 2;
		for (int i = 0; i < TABS.length; i++) {
			int x = 5 + i * (tw + 4);
			boolean on = tab == i;
			Draw.round(g, x, y, tw, 14, 5, on ? accent() : over(mx, my, x, y, tw, 14) ? Theme.CARD_HI : Theme.CARD);
			Draw.textC(g, TABS[i], x + tw / 2 + 1, y + 3, on ? Theme.WHITE : Theme.SUB);
			int idx = i;
			hit(x, y, tw, 14, () -> {
				phone.click();
				tab = idx;
			});
		}
		y += 19;
		account(g, y, Theme.TEXT);
		y += 11;
		g.fill(0, y, Phone.W, 1, Theme.LINE);
		y += 1;

		List<Bank.Lot> lots = shown();
		int h = Phone.BOTTOM - y;
		if (!phone.bank.shopSynced()) {
			Draw.textC(g, "Looking what is on sale..", Phone.W / 2, y + 30, Theme.SUB);
			return;
		}
		if (lots.isEmpty()) {
			int ty = y + 26;
			Draw.textC(g, tab == 0 ? "Nothing on sale" : "You sell nothing", Phone.W / 2, ty, Theme.SUB);
			ty += 13;
			for (String l : Draw.wrap(g, "Tap + to put something from your inventory on sale.", Phone.W - 24)) {
				Draw.textC(g, l, Phone.W / 2, ty, Theme.DIM);
				ty += 10;
			}
			return;
		}
		Scroller sc = scroll[tab];
		sc.view(y, h);
		sc.content(lots.size() * ROW + 2);
		clip(g, 0, y, Phone.W, h);
		int ry = y - sc.off;
		for (Bank.Lot l : lots) {
			if (ry + ROW > y && ry < y + h) {
				if (over(mx, my, 0, ry, Phone.W, ROW)) g.fill(0, ry, Phone.W, ROW, Theme.CARD);
				ItemIcon.draw(g, l.item(), 6, ry + 5, 16);
				boolean can = tab == 1 || phone.bank.canPay(l.d(), l.c());
				int pw = ItemIcon.priceWidth(g, l.d(), l.c());
				ItemIcon.price(g, l.d(), l.c(), Phone.W - 7, ry + 14, can ? Theme.TEXT : Theme.RED);
				String title = l.count() > 1 ? l.count() + " " + l.title() : l.title();
				g.text(Draw.fit(g, title, Phone.W - 34), 27, ry + 4, Theme.TEXT);
				g.text(Draw.fit(g, tab == 1 ? "on sale" : l.sellerName(), Phone.W - 38 - pw), 27, ry + 14, Theme.SUB);
				g.fill(27, ry + ROW - 1, Phone.W - 27, 1, Theme.LINE);
				long id = l.id();
				hit(0, ry, Phone.W, ROW, () -> {
					phone.click();
					phone.launch(new ShopLotApp(id));
				});
			}
			ry += ROW;
		}
		unclip(g);
		sc.bar(g, Phone.W);
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll[tab].wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		scroll[tab].drag(dy);
	}
}
