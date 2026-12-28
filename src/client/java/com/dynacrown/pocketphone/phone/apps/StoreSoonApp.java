package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * The page of an app from the list that is not a download: one every phone has already, or one that
 * is planned. A planned app says plainly that it is not there, and what it waits for.
 */
public final class StoreSoonApp extends App {
	private final Catalog.Planned app;
	private final Scroller scroll = new Scroller();

	public StoreSoonApp(Catalog.Planned app) {
		this.app = app;
	}

	@Override
	public String title() {
		return app.name();
	}

	@Override
	public String usageName() {
		return Catalog.STORE_NAME;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP, vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 6 - scroll.off;
		int begin = y;
		int[] colors = Catalog.GROUP_COLORS[app.group()];

		// A tile with the app's number: planned apps have no icon yet.
		Draw.roundGradient(g, 8, y, 48, 48, 9, app.ready() ? colors[0] : Theme.CARD_HI, app.ready() ? colors[1] : Theme.CARD);
		String num = String.valueOf(app.number());
		g.textScaled(num, 8 + (48 - g.textWidth(num) * 2) / 2 + 1, y + 17, 2, app.ready() ? Theme.WHITE : Theme.SUB);
		int ty = y + 3;
		for (String l : Draw.wrap(g, app.name(), Phone.W - 62 - 6)) {
			g.text(l, 62, ty, Theme.TEXT);
			ty += 10;
		}
		for (String l : Draw.wrap(g, Catalog.GROUPS[app.group()], Phone.W - 62 - 6)) {
			g.text(l, 62, ty + 2, Theme.SUB);
			ty += 10;
		}
		g.text(app.ready() ? "Built in" : "Coming soon", 62, ty + 4, app.ready() ? Theme.GREEN : Theme.YELLOW);
		y = Math.max(y + 54, ty + 18);

		if (app.ready()) {
			button(g, mx, my, 6, y, Phone.W - 12, 18, "Open", accent(), Theme.WHITE, () -> phone.launch(app.open().get()));
			y += 26;
			y = section(g, "THE IDEA", app.does(), y);
			if (app.note() != null) y = section(g, "ON YOUR PHONE NOW", app.note(), y);
		} else {
			Draw.round(g, 6, y, Phone.W - 12, 18, 5, Theme.CARD);
			Draw.textC(g, "Not available yet", Phone.W / 2, y + 5, Theme.DIM);
			y += 26;
			y = section(g, "WHAT IT WILL DO", app.does(), y);
			y = section(g, "WAITS FOR", Catalog.waitsFor(app.why()), y);
		}

		unclip(g);
		scroll.content(y - begin + 10);
		scroll.bar(g, Phone.W);
	}

	private static int section(Gfx g, String head, String text, int y) {
		g.text(head, 8, y, Theme.DIM);
		y += 11;
		var lines = Draw.wrap(g, text, Phone.W - 22);
		Draw.round(g, 5, y, Phone.W - 10, lines.size() * 10 + 8, 6, Theme.CARD);
		int ty = y + 5;
		for (String l : lines) {
			g.text(l, 11, ty, Theme.SUB);
			ty += 10;
		}
		return y + lines.size() * 10 + 8 + 7;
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
