package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Calls;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Messages;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * The Phone app: every phone has it. "People" lists the players and rings one of them, with or
 * without video; "Recents" lists the calls made, taken and missed, and rings back with a tap.
 */
public final class PhoneApp extends App {
	private static final int ROW = 26, LIST_TOP = Phone.TOP + 20;
	/** Middle of the two round buttons of a row in "People"; public so the checks can tap them. */
	public static final int VOICE_X = Phone.W - 35, VIDEO_X = Phone.W - 13;
	private final Scroller scroll = new Scroller();
	private boolean people;
	private boolean chosen;

	@Override
	public String title() {
		return "Phone";
	}

	@Override
	public String usageName() {
		return "Phone";
	}

	@Override
	public void opened() {
		phone.calls.seen();
	}

	/** Shows "People" (true) or "Recents". */
	public void tab(boolean showPeople) {
		people = showPeople;
		chosen = true;
		scroll.off = 0;
	}

	public boolean onPeople() {
		return people;
	}

	private List<Messages.Contact> players() {
		List<Messages.Contact> all = new ArrayList<>();
		if (phone.messages.synced()) {
			all.addAll(phone.messages.contacts());
		} else {
			for (Host.Player p : phone.host.onlinePlayers()) {
				if (p.id().equals(phone.host.playerId())) continue;
				Messages.Contact c = new Messages.Contact();
				c.id = p.id();
				c.name = p.name();
				c.online = true;
				all.add(c);
			}
		}
		// Whoever can pick up comes first.
		all.sort((a, b) -> Boolean.compare(b.online, a.online));
		return all;
	}

	/** Rings a player; says why not when it cannot. */
	public void call(String id, String name, boolean video) {
		String problem = phone.calls.start(id, name, video);
		if (problem != null) {
			phone.sound(Host.Sound.ERROR);
			phone.toast(problem);
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		List<Calls.Entry> log = phone.calls.log();
		if (!chosen) {
			// Somebody with no calls yet wants to make one.
			people = log.isEmpty();
			chosen = true;
		}
		if (phone.calls.unseen() > 0) phone.calls.seen();
		pill(g, mx, my, 5, "Recents", !people, () -> tab(false));
		pill(g, mx, my, 65, "People", people, () -> tab(true));

		int h = Phone.BOTTOM - LIST_TOP;
		scroll.view(LIST_TOP, h);
		if (people) people(g, mx, my, h);
		else recents(g, mx, my, h, log);
	}

	private void pill(Gfx g, int mx, int my, int x, String label, boolean on, Runnable action) {
		boolean hot = over(mx, my, x, Phone.TOP + 3, 56, 13);
		Draw.round(g, x, Phone.TOP + 3, 56, 13, 6, on ? accent() : hot ? Theme.CARD_HI : Theme.CARD);
		Draw.textC(g, label, x + 28, Phone.TOP + 6, on ? Theme.WHITE : Theme.SUB);
		hit(x, Phone.TOP + 3, 56, 13, () -> {
			phone.click();
			action.run();
		});
	}

	private void people(Gfx g, int mx, int my, int h) {
		List<Messages.Contact> all = players();
		if (all.isEmpty()) {
			empty(g, "contacts", "Nobody to call", "Players appear here once they have joined this world.");
			return;
		}
		scroll.content(all.size() * ROW + 4);
		clip(g, 0, LIST_TOP, Phone.W, h);
		int y = LIST_TOP - scroll.off;
		for (Messages.Contact c : all) {
			if (y + ROW > LIST_TOP && y < LIST_TOP + h) {
				Ui.avatar(g, phone, c.id, c.name, 14, y + ROW / 2, 8);
				g.text(Draw.fit(g, c.name, Phone.W - 76), 28, y + 5, Theme.TEXT);
				g.text(c.online ? "Online" : "Offline", 28, y + 15, c.online ? Theme.GREEN : Theme.DIM);
				g.fill(28, y + ROW - 1, Phone.W - 28, 1, Theme.LINE);
				String id = c.id, name = c.name;
				round(g, mx, my, VOICE_X, y + ROW / 2, c.online, "call", () -> call(id, name, false));
				round(g, mx, my, VIDEO_X, y + ROW / 2, c.online, "video", () -> call(id, name, true));
			}
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	private void round(Gfx g, int mx, int my, int cx, int cy, boolean can, String icon, Runnable action) {
		boolean hot = over(mx, my, cx - 10, cy - 10, 21, 21);
		int bg = can ? Theme.GREEN : Theme.CARD_HI;
		Draw.circle(g, cx, cy, 9, hot ? Draw.lighten(bg, 0.14f) : bg);
		Icons.drawC(g, icon, cx, cy, can ? Theme.WHITE : Theme.DIM);
		hit(cx - 10, cy - 11, 21, 23, () -> {
			phone.click();
			action.run();
		});
	}

	private void recents(Gfx g, int mx, int my, int h, List<Calls.Entry> log) {
		if (log.isEmpty()) {
			empty(g, "phone", "No calls yet", "Open People and ring somebody.");
			return;
		}
		scroll.content(log.size() * ROW + 4);
		clip(g, 0, LIST_TOP, Phone.W, h);
		int y = LIST_TOP - scroll.off;
		long now = phone.host.nowMillis();
		for (Calls.Entry e : log) {
			if (y + ROW > LIST_TOP && y < LIST_TOP + h) {
				boolean missed = e.kind.equals("missed");
				if (over(mx, my, 0, y, Phone.W, ROW)) g.fill(0, y, Phone.W, ROW, Theme.CARD);
				Ui.avatar(g, phone, e.peer, e.name, 14, y + ROW / 2, 8);
				String when = Ui.ago(now, e.at);
				g.text(Draw.fit(g, e.name, Phone.W - 36 - g.textWidth(when)), 28, y + 5, missed ? Theme.RED : Theme.TEXT);
				Draw.textR(g, when, Phone.W - 6, y + 5, Theme.DIM);
				Icons.draw(g, e.kind.equals("out") ? "callout" : "callin", 28, y + 16, missed ? Theme.RED : Theme.DIM);
				String what = missed ? "Missed" : e.video ? "Video" : "Voice";
				if (e.seconds > 0) what += ", " + Clip.time(e.seconds * 1000L);
				g.text(what, 36, y + 15, Theme.DIM);
				Icons.draw(g, e.video ? "video" : "call", Phone.W - 6 - Icons.width(e.video ? "video" : "call"), y + 15, Theme.DIM);
				g.fill(28, y + ROW - 1, Phone.W - 28, 1, Theme.LINE);
				hit(0, y, Phone.W, ROW, () -> {
					phone.click();
					call(e.peer, e.name, e.video);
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
