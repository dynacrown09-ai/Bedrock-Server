package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/** The whole list of a hundred apps, group by group: what can be opened or got, and what is still to come. */
public final class StoreListApp extends App {
	private static final int ROW = 19;
	private static final int HEAD = 20;
	private static final String[] FILTERS = {"All", "Ready", "Coming"};

	private final Scroller scroll = new Scroller();
	private int filter;
	/** The names broken into lines, worked out once: a hundred rows are too many to wrap in every frame. */
	private String[][] lines;

	private int rowHeight(int i) {
		return Math.max(ROW, lines[i].length * 10 + 9);
	}

	@Override
	public String title() {
		return "All apps";
	}

	@Override
	public String usageName() {
		return Catalog.STORE_NAME;
	}

	public void showFilter(int f) {
		filter = Math.max(0, Math.min(FILTERS.length - 1, f));
		scroll.toTop();
	}

	private boolean shown(Catalog.Planned p) {
		return filter == 0 || (filter == 1) == p.ready();
	}

	/** Opens what a row stands for: the app itself, its page in the store, or the page that says what it waits for. */
	static void open(Phone phone, Catalog.Planned p) {
		Catalog.Item item = p.item() == null ? null : Catalog.find(p.item());
		phone.launch(item != null ? new StoreItemApp(item) : new StoreSoonApp(p));
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP, vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 4 - scroll.off;
		int begin = y;

		int cw = (Phone.W - 10 - 2 * 4) / 3;
		for (int i = 0; i < FILTERS.length; i++) {
			int x = 5 + i * (cw + 4);
			boolean on = filter == i;
			Draw.round(g, x, y, cw, 14, 5, on ? accent() : over(mx, my, x, y, cw, 14) ? Theme.CARD_HI : Theme.CARD);
			Draw.textC(g, FILTERS[i], x + cw / 2 + 1, y + 3, on ? Theme.WHITE : Theme.SUB);
			int idx = i;
			hit(x, y, cw, 14, () -> {
				phone.click();
				showFilter(idx);
			});
		}
		y += 18;

		if (lines == null) {
			lines = new String[Catalog.PLAN.size()][];
			int room = Phone.W - 6 - StoreApp.PILL_W - 4 - 26;
			for (int i = 0; i < lines.length; i++) lines[i] = Draw.wrap(g, Catalog.PLAN.get(i).name(), room).toArray(new String[0]);
		}
		int group = -1;
		for (int i = 0; i < Catalog.PLAN.size(); i++) {
			Catalog.Planned p = Catalog.PLAN.get(i);
			if (!shown(p)) continue;
			if (p.group() != group) {
				group = p.group();
				if (y + HEAD > top && y < top + vh) {
					int ready = 0, all = 0;
					for (Catalog.Planned q : Catalog.PLAN) {
						if (q.group() != group) continue;
						all++;
						if (q.ready()) ready++;
					}
					g.fill(8, y + 9, 3, 7, Catalog.GROUP_COLORS[group][0]);
					g.text(Draw.fit(g, Catalog.GROUPS[group].toUpperCase(), Phone.W - 50), 14, y + 9, Theme.SUB);
					Draw.textR(g, ready + "/" + all, Phone.W - 8, y + 9, Theme.DIM);
				}
				y += HEAD;
			}
			int rh = rowHeight(i);
			if (y + rh > top && y < top + vh) row(g, mx, my, p, lines[i], y, rh);
			y += rh;
		}
		y += 6;
		for (String l : Draw.wrap(g, "OPEN and GET work today. SOON is planned: tap one to read what it waits for.", Phone.W - 20)) {
			g.text(l, 10, y, Theme.DIM);
			y += 10;
		}
		unclip(g);
		scroll.content(y - begin + 8);
		scroll.bar(g, Phone.W);
	}

	private void row(Gfx g, int mx, int my, Catalog.Planned p, String[] name, int y, int rh) {
		Catalog.Item item = p.item() == null ? null : Catalog.find(p.item());
		int pw = StoreApp.PILL_W, px = Phone.W - 6 - pw, py = y + (rh - StoreApp.PILL_H) / 2;
		boolean onPill = p.ready() && over(mx, my, px - 2, py - 2, pw + 4, StoreApp.PILL_H + 4);
		if (over(mx, my, 0, y, Phone.W, rh) && !onPill) g.fill(0, y, Phone.W, rh, Theme.CARD);
		Draw.textR(g, String.valueOf(p.number()), 22, y + 6, Theme.DIM);
		for (int l = 0; l < name.length; l++) g.text(name[l], 26, y + 6 + l * 10, p.ready() ? Theme.TEXT : Theme.SUB);
		g.fill(26, y + rh - 1, Phone.W - 26, 1, Theme.LINE);
		hit(0, y, Phone.W, rh, () -> {
			phone.click();
			open(phone, p);
		});
		if (item != null) {
			StoreApp.pill(g, phone, item, px, py, pw, StoreApp.PILL_H, onPill, accent());
			hit(px - 2, py - 2, pw + 4, StoreApp.PILL_H + 4, () -> {
				phone.click();
				StoreApp.act(phone, item);
			});
		} else if (p.ready()) {
			Draw.round(g, px, py, pw, StoreApp.PILL_H, 5, onPill ? Theme.LINE : Theme.CARD_HI);
			Draw.textC(g, "OPEN", px + pw / 2 + 1, py + (StoreApp.PILL_H - Gfx.FONT_H) / 2 + 1, accent());
			hit(px - 2, py - 2, pw + 4, StoreApp.PILL_H + 4, () -> {
				phone.click();
				phone.launch(p.open().get());
			});
		} else {
			Draw.textC(g, "SOON", px + pw / 2 + 1, py + (StoreApp.PILL_H - Gfx.FONT_H) / 2 + 1, Theme.DIM);
		}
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
