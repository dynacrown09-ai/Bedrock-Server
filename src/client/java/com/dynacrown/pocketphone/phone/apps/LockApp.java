package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Locks;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * DynaLock: the doors, gates, chests and other blocks you have locked. A lock goes on in the
 * world: hold the phone, crouch and right click the block. Here it is opened again.
 */
public final class LockApp extends App {
	public static final String NAME = "DynaLock";
	public static final int ROW = 28, LIST_TOP = Phone.TOP;
	private static final int FOOT = 24;
	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return NAME;
	}

	@Override
	public void opened() {
		phone.locks.sync();
	}

	/** "Open 0:12", "Open for Alex 0:12" or "Locked". */
	static String state(Locks locks, Locks.Lock l) {
		int left = locks.secondsLeft(l);
		if (left <= 0) return "Locked";
		return (l.who.isEmpty() ? "Open " : "Open for " + l.whoName + " ") + Clip.time(left * 1000L);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!phone.host.serverHasMod()) {
			empty(g, "lock", "No signal", "This server does not run the mod, so it keeps no locks.");
			return;
		}
		Locks locks = phone.locks;
		List<Locks.Lock> all = locks.locks();
		int bottom = Phone.BOTTOM - FOOT;
		g.fill(0, bottom, Phone.W, 1, Theme.LINE);
		Draw.textC(g, "To lock: hold the phone,", Phone.W / 2, bottom + 4, Theme.DIM);
		Draw.textC(g, "crouch and right click.", Phone.W / 2, bottom + 14, Theme.DIM);
		if (all.isEmpty()) {
			int cy = Phone.TOP + 46;
			Draw.circle(g, Phone.W / 2, cy, 17, Theme.CARD);
			BigIcon.draw(g, "lock", Phone.W / 2, cy, 3, accent());
			Draw.textC(g, locks.synced() ? "No locks yet" : "Asking the server..", Phone.W / 2, cy + 26, Theme.TEXT);
			int y = cy + 40;
			for (String l : new String[] {"A locked door, gate,", "chest or barrel opens", "for nobody, you too,", "until you open it here."}) {
				Draw.textC(g, l, Phone.W / 2, y, Theme.DIM);
				y += 10;
			}
			return;
		}
		int h = bottom - LIST_TOP;
		scroll.view(LIST_TOP, h);
		scroll.content(all.size() * ROW + 4);
		clip(g, 0, LIST_TOP, Phone.W, h);
		int y = LIST_TOP - scroll.off;
		for (Locks.Lock l : all) {
			if (y + ROW > LIST_TOP && y < LIST_TOP + h) {
				boolean open = locks.open(l);
				if (over(mx, my, 0, y, Phone.W, ROW) && my < bottom) g.fill(0, y, Phone.W, ROW, Theme.CARD);
				Draw.circle(g, 15, y + 14, 10, open ? 0xFF1F7A4C : 0xFF7A2A2E);
				Icons.drawC(g, open ? "unlock" : "lock", 15, y + 14, Theme.WHITE);
				g.text(Draw.fit(g, l.label(), Phone.W - 40), 30, y + 5, Theme.TEXT);
				g.text(Draw.fit(g, state(locks, l), Phone.W - 40), 30, y + 15, open ? Theme.GREEN : Theme.DIM);
				g.fill(30, y + ROW - 1, Phone.W - 30, 1, Theme.LINE);
				long id = l.id;
				hit(0, y, Phone.W, ROW, () -> {
					phone.click();
					phone.launch(new LockItemApp(id));
				});
			}
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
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
