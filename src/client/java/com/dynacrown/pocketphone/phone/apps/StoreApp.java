package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.DynaStoreIcon;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/** DynaAPP Store: the list of apps and games that can be added to the phone. */
public final class StoreApp extends App {
	private static final int ROW = 35;
	private static final String[] FILTERS = {"All", Catalog.GAMES, Catalog.TOOLS, Catalog.SOCIAL};
	/** Where each filter starts and how wide it is: as wide as its word needs. */
	private static final int[] FILTER_X = {4, 22, 58, 91}, FILTER_W = {16, 34, 31, 31};
	static final int PILL_W = 34;
	static final int PILL_H = 13;

	private final Scroller scroll = new Scroller();
	private int filter;

	/** Shows one group: 0 all, 1 games, 2 tools, 3 social. */
	public void showFilter(int f) {
		filter = Math.max(0, Math.min(FILTERS.length - 1, f));
		scroll.toTop();
	}

	@Override
	public String title() {
		return Catalog.STORE_NAME;
	}

	/** What the button of an app does: open it, or start the download. */
	static void act(Phone phone, Catalog.Item item) {
		if (Catalog.soon(item.id())) return;
		if (phone.store.installed(item.id())) {
			phone.launch(item.make().get());
		} else {
			phone.installer.start(item.id(), item.sizeKb(), phone.host.nowMillis());
		}
	}

	/** GET, a filling bar with the percentage, or OPEN; the plain word SOON for an app that is held back. */
	static void pill(Gfx g, Phone phone, Catalog.Item item, int x, int y, int w, int h, boolean hot, int accent) {
		double p = phone.installer.progress(item.id(), phone.host.nowMillis());
		if (Catalog.soon(item.id())) {
			Draw.textC(g, "SOON", x + w / 2 + 1, y + (h - Gfx.FONT_H) / 2 + 1, Theme.DIM);
		} else if (phone.store.installed(item.id())) {
			Draw.round(g, x, y, w, h, 5, hot ? Theme.LINE : Theme.CARD_HI);
			Draw.textC(g, "OPEN", x + w / 2 + 1, y + (h - Gfx.FONT_H) / 2 + 1, accent);
		} else if (p >= 0) {
			Draw.round(g, x, y, w, h, 5, Theme.CARD_HI);
			int fill = (int) Math.round((w - 2) * p);
			if (fill > 0) {
				g.pushClip(x + 1, y, fill, h);
				Draw.round(g, x, y, w, h, 5, accent);
				g.popClip();
			}
			Draw.textC(g, (int) Math.floor(p * 100) + "%", x + w / 2 + 1, y + (h - Gfx.FONT_H) / 2 + 1, Theme.WHITE);
		} else {
			Draw.round(g, x, y, w, h, 5, hot ? Draw.lighten(accent, 0.15f) : accent);
			Draw.textC(g, "GET", x + w / 2 + 1, y + (h - Gfx.FONT_H) / 2 + 1, Theme.WHITE);
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP;
		int vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 4 - scroll.off;
		int start = y;

		// The shop sign.
		Draw.roundGradient(g, 5, y, Phone.W - 10, 36, 6, 0xFF1F58D0, 0xFF0B1F5A);
		Draw.sprite(g, DynaStoreIcon.PIXELS, DynaStoreIcon.SIZE, DynaStoreIcon.SIZE, 10, y + 5);
		g.text(Draw.fit(g, Catalog.STORE_NAME, Phone.W - 48), 42, y + 8, Theme.WHITE);
		int have = 0;
		for (Catalog.Item i : Catalog.ITEMS) {
			if (phone.store.installed(i.id()) && !Catalog.soon(i.id())) have++;
		}
		g.text(Draw.fit(g, have == 0 ? "Apps & games" : have + "/" + Catalog.available() + " installed", Phone.W - 48), 42, y + 19, 0xC8FFFFFF);
		y += 41;

		// The way to the whole list: what is here, and what is still to come.
		boolean hotAll = over(mx, my, 5, y, Phone.W - 10, 16);
		Draw.round(g, 5, y, Phone.W - 10, 16, 5, hotAll ? Theme.CARD_HI : Theme.CARD);
		g.text(Catalog.PLAN.size() + " apps", 11, y + 4, Theme.TEXT);
		Draw.textR(g, Catalog.planReady() + " ready >", Phone.W - 10, y + 4, accent());
		hit(5, y, Phone.W - 10, 16, () -> {
			phone.click();
			phone.launch(new StoreListApp());
		});
		y += 20;

		// Filter.
		for (int i = 0; i < FILTERS.length; i++) {
			int x = FILTER_X[i], cw = FILTER_W[i];
			boolean on = filter == i;
			boolean hot = over(mx, my, x, y, cw, 14);
			Draw.round(g, x, y, cw, 14, 5, on ? accent() : hot ? Theme.CARD_HI : Theme.CARD);
			Draw.textC(g, FILTERS[i], x + cw / 2 + 1, y + 3, on ? Theme.WHITE : Theme.SUB);
			int idx = i;
			hit(x, y, cw, 14, () -> {
				phone.click();
				filter = idx;
				scroll.toTop();
			});
		}
		y += 18;

		for (Catalog.Item item : Catalog.ITEMS) {
			if (filter != 0 && !item.category().equals(FILTERS[filter])) continue;
			if (y + ROW > top && y < top + vh) row(g, mx, my, item, y);
			y += ROW;
		}
		y += 4;
		for (String l : Draw.wrap(g, "Everything here is free and comes with the phone. Getting an app adds it to your home screen.", Phone.W - 20)) {
			g.text(l, 10, y, Theme.DIM);
			y += 10;
		}

		unclip(g);
		scroll.content(y - start + 8);
		scroll.bar(g, Phone.W);
	}

	private void row(Gfx g, int mx, int my, Catalog.Item item, int y) {
		int px = Phone.W - 6 - PILL_W, py = y + 16;
		boolean onPill = over(mx, my, px - 2, py - 2, PILL_W + 4, PILL_H + 4);
		if (over(mx, my, 0, y, Phone.W, ROW) && !onPill) g.fill(0, y, Phone.W, ROW, Theme.CARD);
		AppIcon.draw(g, item.icon(), 8, y + 4, item.top(), item.bottom(), false);
		g.text(Draw.fit(g, item.name(), Phone.W - 40 - 6), 40, y + 6, Theme.TEXT);
		boolean busy = phone.installer.active(item.id());
		g.text(busy ? "Getting.." : item.category(), 40, y + 18, Theme.SUB);
		g.fill(40, y + ROW - 1, Phone.W - 40, 1, Theme.LINE);
		// The row opens the page of the app; the button, registered after it, wins where they overlap.
		hit(0, y, Phone.W, ROW, () -> {
			phone.click();
			phone.launch(new StoreItemApp(item));
		});
		pill(g, phone, item, px, py, PILL_W, PILL_H, onPill, accent());
		hit(px - 2, py - 2, PILL_W + 4, PILL_H + 4, () -> {
			phone.click();
			act(phone, item);
		});
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		scroll.drag(dy);
	}
}
