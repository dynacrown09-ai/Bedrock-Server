package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Deck;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Music;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Music: the player's own songs, the .ogg and .wav files they put into the phone's music folder.
 * This screen lists them; a tap plays one, and the bar at the bottom leads to the player.
 */
public final class MusicApp extends App {
	public static final String NAME = "Music";
	public static final int ROW = 22, BAR_H = 30;
	/** Top of the first row, and the middle of the bar's play button: public for the checks. */
	public static final int LIST_TOP = Phone.TOP;
	public static final int BAR_PLAY_X = Phone.W - 36, BAR_NEXT_X = Phone.W - 14;
	private final Scroller scroll = new Scroller();

	@Override
	public String title() {
		return NAME;
	}

	@Override
	public String action() {
		return "flip";
	}

	@Override
	public void onAction() {
		phone.music.scan();
		int n = phone.music.songs().size();
		phone.toast(n == 0 ? "No songs found" : n == 1 ? "1 song" : n + " songs");
	}

	@Override
	public String action2() {
		return "folder";
	}

	@Override
	public void onAction2() {
		openFolder();
	}

	private void openFolder() {
		phone.music.songs();
		if (!phone.host.openFolder(phone.music.dir())) phone.toast(phone.music.dirText());
	}

	@Override
	public void opened() {
		phone.music.scan();
	}

	/** Bars that dance while a song plays. */
	static void dancing(Gfx g, Phone phone, int x, int y, int n, int h, float level, int color) {
		double t = phone.animSeconds();
		for (int i = 0; i < n; i++) {
			double sway = 0.5 + 0.5 * Math.sin(t * (7 + i * 2.1) + i * 1.9);
			int bh = 1 + (int) Math.round(Math.min(1, 0.25 + level * 1.6) * sway * (h - 1));
			g.fill(x + i * 3, y + h - bh, 2, bh, color);
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Music m = phone.music;
		List<Music.Song> songs = m.songs();
		if (songs.isEmpty()) {
			int cy = Phone.TOP + 34;
			Draw.circle(g, Phone.W / 2, cy, 17, Theme.CARD);
			BigIcon.draw(g, "note", Phone.W / 2, cy, 3, accent());
			Draw.textC(g, "No songs yet", Phone.W / 2, cy + 26, Theme.TEXT);
			int y = cy + 40;
			for (String l : new String[] {"Put your own .ogg or", ".wav files into", ".minecraft/pocketphone/", "music", "and tap refresh."}) {
				Draw.textC(g, l, Phone.W / 2, y, l.startsWith(".mine") || l.equals("music") ? Theme.SUB : Theme.DIM);
				y += 10;
			}
			button(g, mx, my, 16, y + 8, Phone.W - 32, 17, "Open the folder", accent(), Theme.WHITE, this::openFolder);
			return;
		}
		Music.Song cur = m.current();
		int bottom = Phone.BOTTOM - (cur != null ? BAR_H : 0);
		int h = bottom - LIST_TOP;
		scroll.view(LIST_TOP, h);
		scroll.content(songs.size() * ROW + 4);
		clip(g, 0, LIST_TOP, Phone.W, h);
		int y = LIST_TOP - scroll.off;
		for (int i = 0; i < songs.size(); i++, y += ROW) {
			if (y + ROW <= LIST_TOP || y >= bottom) continue;
			Music.Song s = songs.get(i);
			boolean on = s == cur;
			if (over(mx, my, 0, y, Phone.W, ROW) && my < bottom) g.fill(0, y, Phone.W, ROW, Theme.CARD);
			if (on && m.deck.playing()) dancing(g, phone, 6, y + 6, 3, 9, m.deck.level(), accent());
			else if (on) Icons.draw(g, "pause", 6, y + 7, accent());
			else Draw.textC(g, String.valueOf(i + 1), 10, y + 7, Theme.DIM);
			String len = s.millis >= 0 ? Clip.time(s.millis) : "";
			g.text(Draw.fit(g, s.title, Phone.W - 26), 20, y + 3, s.failed ? Theme.RED : on ? accent() : Theme.TEXT);
			String sub = s.failed ? "Cannot be played" : s.artist.isEmpty() ? (s.file.getFileName().toString().toLowerCase().endsWith(".ogg") ? "OGG" : "WAV") : s.artist;
			g.text(Draw.fit(g, sub, Phone.W - 30 - g.textWidth(len)), 20, y + 12, Theme.DIM);
			Draw.textR(g, len, Phone.W - 6, y + 12, Theme.DIM);
			g.fill(20, y + ROW - 1, Phone.W - 20, 1, Theme.LINE);
			int index = i;
			hit(0, y, Phone.W, ROW, () -> {
				phone.click();
				if (phone.music.currentIndex() == index) phone.launch(new MusicPlayApp());
				else phone.music.play(index);
			});
		}
		unclip(g);
		scroll.bar(g, Phone.W);
		if (cur != null) bar(g, mx, my, m, cur, bottom);
	}

	/** What plays, at the foot of the list: a tap opens the player. */
	private void bar(Gfx g, int mx, int my, Music m, Music.Song cur, int y) {
		g.fill(0, y, Phone.W, BAR_H, Theme.CARD);
		long len = m.deck.lengthMs(), pos = m.deck.positionMs();
		g.fill(0, y, Phone.W, 2, Theme.LINE);
		if (len > 0) g.fill(0, y, (int) (Phone.W * Math.min(len, pos) / len), 2, accent());
		hit(0, y, Phone.W, BAR_H, () -> {
			phone.click();
			phone.launch(new MusicPlayApp());
		});
		Draw.roundGradient(g, 5, y + 6, 18, 18, 4, MusicPlayApp.tint(cur.title, 0), MusicPlayApp.tint(cur.title, 1));
		Icons.drawC(g, "note", 14, y + 15, Theme.WHITE);
		g.text(Draw.fit(g, cur.title, Phone.W - 76), 27, y + 7, Theme.TEXT);
		boolean loading = m.deck.state() == Deck.State.LOADING;
		g.text(Draw.fit(g, loading ? "Loading.." : cur.artist.isEmpty() ? Clip.time(pos) + " / " + Clip.time(len) : cur.artist, Phone.W - 76), 27, y + 17, Theme.DIM);
		round(g, mx, my, BAR_PLAY_X, y + 16, 9, accent(), m.deck.playing() ? "pause" : "play", m::toggle);
		round(g, mx, my, BAR_NEXT_X, y + 16, 9, Theme.CARD_HI, "next", m::next);
	}

	private void round(Gfx g, int mx, int my, int cx, int cy, int r, int bg, String icon, Runnable action) {
		boolean hot = over(mx, my, cx - r, cy - r, 2 * r + 1, 2 * r + 1);
		Draw.circle(g, cx, cy, r, hot ? Draw.lighten(bg, 0.14f) : bg);
		Icons.drawC(g, icon, cx + (icon.equals("play") ? 1 : 0), cy, Theme.WHITE);
		hit(cx - r - 1, cy - r - 2, 2 * r + 3, 2 * r + 5, () -> {
			phone.click();
			action.run();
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
