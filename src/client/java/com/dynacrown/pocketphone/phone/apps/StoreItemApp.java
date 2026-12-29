package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Installer;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/** The page of one app in the DynaAPP Store: what it is, and the button to get, open or remove it. */
public final class StoreItemApp extends App {
	private final Catalog.Item item;
	private final Scroller scroll = new Scroller();
	private boolean confirmRemove;

	public StoreItemApp(Catalog.Item item) {
		this.item = item;
	}

	@Override
	public String title() {
		return item.name();
	}

	@Override
	public String usageName() {
		return Catalog.STORE_NAME;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int top = Phone.TOP;
		int vh = Phone.BOTTOM - top;
		scroll.view(top, vh);
		clip(g, 0, top, Phone.W, vh);
		int y = top + 6 - scroll.off;
		int start = y;
		boolean soon = Catalog.soon(item.id());
		boolean installed = phone.store.installed(item.id()) && !soon;
		long now = phone.host.nowMillis();
		double p = phone.installer.progress(item.id(), now);

		// Large icon, with the name and the facts beside it.
		AppIcon.drawBig(g, item.icon(), 8, y, item.top(), item.bottom());
		int ty = y + 3;
		for (String l : Draw.wrap(g, item.name(), Phone.W - 62 - 6)) {
			g.text(l, 62, ty, Theme.TEXT);
			ty += 10;
		}
		g.text(item.category(), 62, ty + 2, Theme.SUB);
		g.text(Catalog.sizeText(item.sizeKb()), 62, ty + 12, Theme.SUB);
		if (soon) g.text("Coming soon", 62, ty + 22, Theme.YELLOW);
		else if (installed) g.text("Installed", 62, ty + 22, Theme.GREEN);
		y += 54;

		for (String l : Draw.wrap(g, item.tagline(), Phone.W - 16)) {
			g.text(l, 8, y, Theme.TEXT);
			y += 10;
		}
		y += 4;

		// Get, the download itself, or open; none of them for an app that is held back.
		if (soon) {
			Draw.round(g, 6, y, Phone.W - 12, 18, 5, Theme.CARD);
			Draw.textC(g, "Not available yet", Phone.W / 2, y + 5, Theme.DIM);
			y += 26;
			y = section(g, "COMING SOON", "This app is not switched on yet. It comes with a later update of the phone.", y - 4);
			y -= 4;
		} else if (p >= 0 && !installed) {
			Draw.round(g, 6, y, Phone.W - 12, 18, 5, Theme.CARD_HI);
			int fill = (int) Math.round((Phone.W - 14) * p);
			if (fill > 0) {
				g.pushClip(7, y, fill, 18);
				Draw.round(g, 6, y, Phone.W - 12, 18, 5, accent());
				g.popClip();
			}
			long total = Installer.duration(item.sizeKb());
			int kb = (int) Math.round(item.sizeKb() * p);
			Draw.textC(g, kb + " of " + item.sizeKb() + " KB", Phone.W / 2, y + 5, Theme.WHITE);
			y += 21;
			long left = Math.max(1, Math.round(total * (1 - p) / 1000.0));
			Draw.textC(g, "About " + left + " s left", Phone.W / 2, y, Theme.DIM);
			y += 12;
		} else {
			button(g, mx, my, 6, y, Phone.W - 12, 18, installed ? "Open" : "Get", accent(), Theme.WHITE, () -> {
				confirmRemove = false;
				StoreApp.act(phone, item);
			});
			y += 22;
		}

		y += 4;
		y = section(g, "ABOUT", item.about(), y);
		if (item.controls() != null) y = section(g, item.category().equals(Catalog.GAMES) ? "HOW TO PLAY" : "GOOD TO KNOW", item.controls(), y);
		for (Catalog.Planned plan : Catalog.PLAN) {
			if (item.id().equals(plan.item()) && plan.note() != null) y = section(g, "NO. " + plan.number() + ": " + plan.name().toUpperCase(), plan.note(), y);
		}

		if (installed) {
			button(g, mx, my, 6, y, Phone.W - 12, 16, confirmRemove ? "Tap again to remove" : "Remove from phone", confirmRemove ? Theme.RED : Theme.CARD_HI, Theme.TEXT, () -> {
				if (confirmRemove) {
					phone.store.uninstall(item.id());
					phone.save();
					phone.toast(item.name() + " removed");
				}
				confirmRemove = !confirmRemove;
			});
			y += 20;
			String kept = item.id().equals(Catalog.CHATGPT) ? "Your chats stay on the server." : item.category().equals(Catalog.GAMES) ? "Your best scores are kept." : "";
			for (String l : kept.isEmpty() ? java.util.List.<String>of() : Draw.wrap(g, kept, Phone.W - 20)) {
				Draw.textC(g, l, Phone.W / 2, y, Theme.DIM);
				y += 10;
			}
		}

		unclip(g);
		scroll.content(y - start + 10);
		scroll.bar(g, Phone.W);
	}

	private int section(Gfx g, String head, String text, int y) {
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
