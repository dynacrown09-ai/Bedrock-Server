package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Live;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * DynaStream: who is live right now, and the button that puts you live yourself. A stream shows
 * what the phone's camera sees and carries the maker's voice; anybody on the server can watch.
 */
public final class StreamApp extends App {
	public static final String NAME = "DynaStream";
	private static final int CARD_H = 62, ROW = 30;
	/** The Go live button and the first row: public for the checks. */
	public static final int GO_Y = Phone.TOP + 38, LIST_TOP = Phone.TOP + CARD_H + 14;
	private final Scroller scroll = new Scroller();
	private final TextField title = new TextField(Protocol.LIVE_TITLE, false);
	private boolean wasLive;

	public StreamApp() {
		title.placeholder = "What are you up to?";
	}

	@Override
	public String title() {
		return NAME;
	}

	@Override
	public void opened() {
		phone.live.sync();
		wasLive = phone.live.live();
	}

	/** Types the title of the stream, for the checks. */
	public void title(String text) {
		title.set(text);
	}

	public void goLive() {
		String why = phone.live.start(title.text());
		if (why != null) {
			phone.sound(Host.Sound.ERROR);
			phone.toast(why);
		}
	}

	@Override
	public void tick() {
		// The server has said yes: the stream's own screen comes up.
		boolean now = phone.live.live();
		if (now && !wasLive) phone.launch(new LiveApp());
		wasLive = now;
	}

	static void livePill(Gfx g, int x, int y) {
		Draw.round(g, x, y, 23, 9, 3, Theme.RED);
		g.text("LIVE", x + 3, y + 1, Theme.WHITE);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Live l = phone.live;
		int top = Phone.TOP;
		if (!phone.host.serverHasMod()) {
			empty(g, "stream", "No signal", "This server does not run the mod, so nobody can be reached.");
			return;
		}
		// Your own stream.
		Draw.round(g, 5, top + 5, Phone.W - 10, CARD_H - 6, 6, Theme.CARD);
		if (l.live()) {
			livePill(g, 11, top + 11);
			g.text(Clip.time(l.seconds() * 1000L), 38, top + 12, Theme.TEXT);
			Icons.draw(g, "eye", Phone.W - 34, top + 13, Theme.SUB);
			g.text(String.valueOf(l.viewers()), Phone.W - 24, top + 12, Theme.SUB);
			g.text(Draw.fit(g, l.title().isEmpty() ? "You are live" : l.title(), Phone.W - 24), 11, top + 25, Theme.SUB);
			button(g, mx, my, 11, GO_Y, 50, 16, "Open", accent(), Theme.WHITE, () -> phone.launch(new LiveApp()));
			button(g, mx, my, 65, GO_Y, 50, 16, "End", Theme.RED, Theme.WHITE, () -> phone.live.stop());
		} else {
			g.text("GO LIVE", 11, top + 10, Theme.DIM);
			Draw.round(g, 10, top + 20, Phone.W - 20, 15, 4, Theme.BG);
			title.render(g, 14, top + 24, Phone.W - 28, phone.focused(title), phone.ticks, Theme.TEXT);
			hit(10, top + 20, Phone.W - 20, 15, () -> phone.focus(title));
			boolean busy = l.starting();
			button(g, mx, my, 10, GO_Y, Phone.W - 20, 16, busy ? "Starting.." : "Go live", busy ? Theme.CARD_HI : Theme.RED, Theme.WHITE, this::goLive);
		}
		g.text("LIVE NOW", 8, top + CARD_H + 3, Theme.DIM);

		List<Live.Info> all = new java.util.ArrayList<>();
		for (Live.Info i : l.lives()) {
			if (!i.id.equals(phone.host.playerId())) all.add(i);
		}
		int h = Phone.BOTTOM - LIST_TOP;
		if (all.isEmpty()) {
			int cy = LIST_TOP + h / 2 - 22;
			Icons.drawC(g, "stream", Phone.W / 2, cy, Theme.DIM);
			Draw.textC(g, "Nobody is live", Phone.W / 2, cy + 14, Theme.SUB);
			Draw.textC(g, "Streams of other players", Phone.W / 2, cy + 26, Theme.DIM);
			Draw.textC(g, "appear here.", Phone.W / 2, cy + 36, Theme.DIM);
			said(g, l);
			return;
		}
		scroll.view(LIST_TOP, h);
		scroll.content(all.size() * ROW + 4);
		clip(g, 0, LIST_TOP, Phone.W, h);
		int y = LIST_TOP - scroll.off;
		for (Live.Info i : all) {
			if (y + ROW > LIST_TOP && y < LIST_TOP + h) {
				if (over(mx, my, 0, y, Phone.W, ROW)) g.fill(0, y, Phone.W, ROW, Theme.CARD);
				Draw.circle(g, 15, y + 14, 11, Theme.RED);
				Draw.circle(g, 15, y + 14, 10, Theme.BG);
				Ui.avatar(g, phone, i.id, i.name, 15, y + 14, 8);
				g.text(Draw.fit(g, i.name, Phone.W - 62), 31, y + 4, Theme.TEXT);
				livePill(g, Phone.W - 29, y + 3);
				String sub = i.title.isEmpty() ? "Live for " + Clip.time(Math.max(0, phone.host.nowMillis() - i.since)) : i.title;
				g.text(Draw.fit(g, sub, Phone.W - 60), 31, y + 15, Theme.DIM);
				Icons.draw(g, "eye", Phone.W - 26, y + 17, Theme.DIM);
				g.text(String.valueOf(i.viewers), Phone.W - 16, y + 16, Theme.DIM);
				g.fill(31, y + ROW - 1, Phone.W - 31, 1, Theme.LINE);
				String id = i.id;
				hit(0, y, Phone.W, ROW, () -> {
					phone.click();
					watch(id);
				});
			}
			y += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
		said(g, l);
	}

	/** What went wrong or ended, in a strip at the bottom; a tap puts it away. */
	private void said(Gfx g, Live l) {
		if (l.note().isEmpty()) return;
		List<String> lines = Draw.wrap(g, l.note(), Phone.W - 24);
		int n = Math.min(3, lines.size()), bh = n * 10 + 7, by = Phone.BOTTOM - bh - 4;
		Draw.round(g, 6, by, Phone.W - 12, bh, 4, 0xF0471C22);
		for (int i = 0; i < n; i++) Draw.textC(g, lines.get(i), Phone.W / 2, by + 4 + i * 10, 0xFFFFD9D9);
		hit(6, by, Phone.W - 12, bh, l::clearNote);
	}

	/** Lines of text under each other, centred; returns the y below them. */
	static int wrapC(Gfx g, String text, int y, int color) {
		for (String line : Draw.wrap(g, text, Phone.W - 20)) {
			Draw.textC(g, line, Phone.W / 2, y, color);
			y += 10;
		}
		return y;
	}

	/** Opens somebody's stream. */
	public void watch(String id) {
		if (phone.live.live()) {
			phone.toast("End your own stream first");
			return;
		}
		phone.live.watch(id);
		phone.launch(new WatchApp(id));
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER && !phone.live.live()) {
			goLive();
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
		scroll.drag(dy);
	}
}
