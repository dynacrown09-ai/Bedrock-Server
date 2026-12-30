package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Locks;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * One lock: open it for a number of seconds, for everybody or for one player; lock it again
 * before the time is up; give it a name; take it off.
 */
public final class LockItemApp extends App {
	private static final int[] QUICK = {10, 30, 60, 300};
	private static final String[] QUICK_NAMES = {"10s", "30s", "1m", "5m"};
	private static final int WHO_ROW = 13;
	/** Where things are, for the checks. */
	public static final int SECS_Y = Phone.TOP + 70, WHO_TOP = Phone.TOP + 99, WHO_H = 3 * WHO_ROW + 6;
	public static final int OPEN_Y = Phone.TOP + 149, FOOT_Y = Phone.TOP + 171;
	private final long id;
	private final TextField secs = new TextField(4, false);
	private final Scroller scroll = new Scroller();
	/** Who the lock opens for: empty for everybody. */
	private String who = "";
	private boolean sure;

	public LockItemApp(long id) {
		this.id = id;
		secs.allowed = "0123456789";
		secs.set("10");
		secs.cursorToEnd();
	}

	@Override
	public String title() {
		Locks.Lock l = phone.locks.find(id);
		return l == null ? LockApp.NAME : l.label();
	}

	@Override
	public String usageName() {
		return LockApp.NAME;
	}

	@Override
	public void opened() {
		// The seconds can be typed straight away.
		phone.focus(secs);
	}

	@Override
	public String action() {
		return phone.locks.find(id) == null ? null : "edit";
	}

	@Override
	public void onAction() {
		Locks.Lock l = phone.locks.find(id);
		if (l == null) return;
		phone.launch(new NameApp("Name the lock", LockApp.NAME, "Your own name for it, such as \"Front door\". Leave it empty for the block's name.", l.name,
				Protocol.LOCK_NAME_MAX, name -> {
					phone.locks.rename(id, name);
					return null;
				}));
	}

	/** Sets the seconds, for the checks and the quick buttons. */
	public void seconds(int n) {
		secs.set(String.valueOf(n));
		secs.cursorToEnd();
	}

	public int seconds() {
		try {
			return Math.max(0, Math.min(Protocol.LOCK_MAX_SECS, Integer.parseInt(secs.text())));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** For whom: a player's id, or empty for everybody. */
	public void who(String playerId) {
		who = playerId == null ? "" : playerId;
	}

	/** The Open button. */
	public void open() {
		int n = seconds();
		if (n <= 0) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Type the seconds first");
			phone.focus(secs);
			return;
		}
		phone.locks.open(id, n, who);
	}

	public void shut() {
		phone.locks.shut(id);
	}

	/** Takes the lock off: the first tap asks, the second does it. */
	public void remove() {
		if (!sure) {
			sure = true;
			return;
		}
		phone.locks.remove(id);
		phone.pop();
	}

	private List<Host.Player> players() {
		List<Host.Player> all = new ArrayList<>();
		String me = phone.host.playerId();
		all.add(new Host.Player("", "Everyone"));
		all.add(new Host.Player(me, "Only me"));
		for (Host.Player p : phone.host.onlinePlayers()) {
			if (!p.id().equals(me)) all.add(p);
		}
		return all;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Locks locks = phone.locks;
		Locks.Lock l = locks.find(id);
		if (l == null) {
			empty(g, "lock", "This lock is gone", "It was taken off, or its block was destroyed.");
			return;
		}
		int top = Phone.TOP, cx = Phone.W / 2;
		boolean open = locks.open(l);
		Draw.circle(g, cx, top + 20, 14, open ? 0xFF1F7A4C : 0xFF7A2A2E);
		BigIcon.draw(g, open ? "unlock" : "lock", cx, top + 20, 2, Theme.WHITE);
		Draw.textC(g, Draw.fit(g, l.name.isEmpty() ? l.title : l.title + " \"" + l.name + "\"", Phone.W - 12), cx, top + 39, Theme.TEXT);
		Draw.textC(g, Draw.fit(g, l.x + " " + l.y + " " + l.z + "  " + Ui.dimName(l.dim), Phone.W - 12), cx, top + 49, Theme.DIM);

		if (open) {
			String time = Clip.time(locks.secondsLeft(l) * 1000L);
			int tw = g.textWidth(time) * 2;
			g.textScaled(time, cx - tw / 2, top + 74, 2, Theme.GREEN);
			Draw.textC(g, l.who.isEmpty() ? "Open for everyone" : "Open for " + l.whoName, cx, top + 98, Theme.SUB);
			Draw.textC(g, l.swings ? (l.who.isEmpty() ? "It stands open." : "Only they can move it.") : (l.who.isEmpty() ? "Anyone can look inside." : "Only they can look inside."), cx, top + 110,
					Theme.DIM);
			button(g, mx, my, 10, OPEN_Y, Phone.W - 20, 17, "Lock now", Theme.RED, Theme.WHITE, this::shut);
		} else {
			g.text("OPEN FOR", 8, top + 60, Theme.DIM);
			Draw.round(g, 6, SECS_Y, 26, 15, 4, Theme.CARD);
			secs.render(g, 10, SECS_Y + 4, 20, phone.focused(secs), phone.ticks, Theme.TEXT);
			hit(6, SECS_Y, 26, 15, () -> phone.focus(secs));
			g.text("s", 34, SECS_Y + 4, Theme.SUB);
			for (int i = 0; i < QUICK.length; i++) {
				int x = 41 + i * 20, n = QUICK[i];
				boolean on = seconds() == n;
				boolean hot = over(mx, my, x, SECS_Y, 19, 15);
				Draw.round(g, x, SECS_Y, 19, 15, 4, on ? accent() : hot ? Theme.CARD_HI : Theme.CARD);
				Draw.textC(g, QUICK_NAMES[i], x + 10, SECS_Y + 4, on ? Theme.WHITE : Theme.SUB);
				hit(x, SECS_Y, 19, 15, () -> {
					phone.click();
					seconds(n);
				});
			}
			g.text("FOR WHOM", 8, top + 89, Theme.DIM);
			List<Host.Player> all = players();
			// Somebody who was picked and has left since: back to everybody.
			boolean there = false;
			for (Host.Player p : all) there |= p.id().equals(who);
			if (!there) who = "";
			Draw.round(g, 8, WHO_TOP, Phone.W - 16, WHO_H, 4, Theme.CARD);
			scroll.view(WHO_TOP + 3, WHO_H - 6);
			scroll.content(all.size() * WHO_ROW);
			clip(g, 8, WHO_TOP + 3, Phone.W - 16, WHO_H - 6);
			int y = WHO_TOP + 3 - scroll.off;
			for (Host.Player p : all) {
				if (y + WHO_ROW > WHO_TOP && y < WHO_TOP + WHO_H) {
					boolean on = p.id().equals(who);
					if (over(mx, my, 8, y, Phone.W - 16, WHO_ROW)) g.fill(9, y, Phone.W - 18, WHO_ROW, Theme.CARD_HI);
					Draw.circle(g, 17, y + 6, 4, on ? accent() : Theme.LINE);
					if (on) Draw.circle(g, 17, y + 6, 2, Theme.WHITE);
					else Draw.circle(g, 17, y + 6, 3, Theme.CARD);
					g.text(Draw.fit(g, p.name(), Phone.W - 46), 26, y + 3, on ? Theme.TEXT : Theme.SUB);
					String pid = p.id();
					hit(8, y, Phone.W - 16, WHO_ROW, () -> {
						phone.click();
						who(pid);
					});
				}
				y += WHO_ROW;
			}
			unclip(g);
			scroll.bar(g, Phone.W - 9);
			button(g, mx, my, 10, OPEN_Y, Phone.W - 20, 17, "Open", 0xFF2FA866, Theme.WHITE, this::open);
		}
		boolean hot = over(mx, my, 10, FOOT_Y, Phone.W - 20, 13);
		Draw.textC(g, sure ? "Tap again to take the lock off" : "Take the lock off", cx, FOOT_Y + 3, sure || hot ? Theme.RED : Theme.DIM);
		hit(10, FOOT_Y, Phone.W - 20, 13, () -> {
			phone.click();
			remove();
		});
	}

	@Override
	public boolean key(Key k) {
		Locks.Lock l = phone.locks.find(id);
		if (k == Key.ENTER && l != null && !phone.locks.open(l)) {
			open();
			return true;
		}
		return false;
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		if (y >= WHO_TOP - 4 && y < WHO_TOP + WHO_H + 4) scroll.drag(dy);
	}
}
