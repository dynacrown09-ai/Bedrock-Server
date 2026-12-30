package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Deck;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Music;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** The player: the song that plays, where it is, and the buttons a music player has. */
public final class MusicPlayApp extends App {
	private static final int ART = 66;
	/** Where things are, for the checks. */
	public static final int SEEK_X = 12, SEEK_W = Phone.W - 24, SEEK_Y = Phone.TOP + 110;
	public static final int KEYS_Y = Phone.TOP + 141;
	public static final int SHUFFLE_X = 15, PREV_X = 39, PLAY_X = Phone.W / 2, NEXT_X = Phone.W - 39, REPEAT_X = Phone.W - 15;
	public static final int VOL_Y = Phone.TOP + 166, VOL_X = 22, VOL_W = Phone.W - 60;
	private static final int[][] TINTS = {
		{0xFFFF7A59, 0xFFB81E5A}, {0xFF5B8CFF, 0xFF3A2BB8}, {0xFF35D6C2, 0xFF0E6F8A}, {0xFFFFC14A, 0xFFE0661E},
		{0xFFB48CFF, 0xFF5A2FC8}, {0xFF6BE08A, 0xFF138A6A}, {0xFFFF8FB0, 0xFF9B3FE0}, {0xFF7AC8FF, 0xFF1E56D6},
	};

	/** A colour for a song, always the same one for the same name: {@code which} 0 is the top of its picture, 1 the bottom. */
	static int tint(String name, int which) {
		return TINTS[Math.floorMod(name.hashCode(), TINTS.length)][which];
	}

	@Override
	public String title() {
		return "Now playing";
	}

	@Override
	public String usageName() {
		return MusicApp.NAME;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Music m = phone.music;
		Music.Song s = m.current();
		if (s == null) {
			empty(g, "note", "Nothing plays", "Pick a song from the list.");
			return;
		}
		int cx = Phone.W / 2, top = Phone.TOP + 8;
		Draw.roundGradient(g, cx - ART / 2, top, ART, ART, 8, tint(s.title, 0), tint(s.title, 1));
		BigIcon.draw(g, "note", cx, top + ART / 2 - 4, 4, 0xF0FFFFFF);
		if (m.deck.playing()) MusicApp.dancing(g, phone, cx - 16, top + ART - 14, 11, 9, m.deck.level(), 0xD0FFFFFF);
		Draw.textC(g, Draw.fit(g, s.title, Phone.W - 16), cx, top + ART + 7, Theme.TEXT);
		Deck.State st = m.deck.state();
		String sub = st == Deck.State.LOADING ? "Loading.." : s.failed ? "Cannot be played" : s.artist.isEmpty() ? "Your music" : s.artist;
		Draw.textC(g, Draw.fit(g, sub, Phone.W - 16), cx, top + ART + 18, s.failed ? Theme.RED : Theme.SUB);

		// Where the song is; a tap or a drag moves it.
		long len = m.deck.lengthMs(), pos = Math.min(len, m.deck.positionMs());
		Draw.round(g, SEEK_X, SEEK_Y, SEEK_W, 3, 1, Theme.CARD_HI);
		int done = len > 0 ? (int) (SEEK_W * pos / len) : 0;
		if (done > 0) Draw.round(g, SEEK_X, SEEK_Y, Math.max(3, done), 3, 1, accent());
		Draw.circle(g, SEEK_X + done, SEEK_Y + 1, 3, Theme.WHITE);
		g.text(Clip.time(pos), SEEK_X, SEEK_Y + 7, Theme.DIM);
		Draw.textR(g, len > 0 ? Clip.time(len) : "-:--", SEEK_X + SEEK_W, SEEK_Y + 7, Theme.DIM);
		int parts = 24;
		for (int i = 0; i < parts; i++) {
			int x0 = SEEK_X + SEEK_W * i / parts, x1 = SEEK_X + SEEK_W * (i + 1) / parts;
			long to = len * i / (parts - 1);
			hit(x0, SEEK_Y - 5, x1 - x0, 13, () -> phone.music.deck.seek(to));
		}

		boolean sh = m.shuffle();
		int rp = m.repeat();
		small(g, mx, my, SHUFFLE_X, KEYS_Y, "shuffle", sh ? accent() : Theme.DIM, () -> phone.music.shuffle(!phone.music.shuffle()));
		small(g, mx, my, PREV_X, KEYS_Y, "prev", Theme.TEXT, m::previous);
		boolean hot = over(mx, my, PLAY_X - 13, KEYS_Y - 13, 27, 27);
		Draw.circle(g, PLAY_X, KEYS_Y, 13, hot ? Draw.lighten(accent(), 0.14f) : accent());
		Icons.drawC(g, m.deck.playing() ? "pause" : "play", PLAY_X + (m.deck.playing() ? 0 : 1), KEYS_Y, Theme.WHITE);
		hit(PLAY_X - 14, KEYS_Y - 14, 29, 29, () -> {
			phone.click();
			phone.music.toggle();
		});
		small(g, mx, my, NEXT_X, KEYS_Y, "next", Theme.TEXT, m::next);
		small(g, mx, my, REPEAT_X, KEYS_Y, "flip", rp == Music.REPEAT_OFF ? Theme.DIM : accent(), () -> phone.music.repeat(phone.music.repeat() + 1));
		if (rp == Music.REPEAT_ONE) g.text("1", REPEAT_X + 5, KEYS_Y - 9, accent());

		// How loud.
		Icons.draw(g, "note", 9, VOL_Y - 2, Theme.DIM);
		float v = m.deck.volume();
		Draw.round(g, VOL_X, VOL_Y, VOL_W, 3, 1, Theme.CARD_HI);
		int vw = Math.round(VOL_W * v);
		if (vw > 0) Draw.round(g, VOL_X, VOL_Y, Math.max(3, vw), 3, 1, Theme.SUB);
		Draw.circle(g, VOL_X + vw, VOL_Y + 1, 3, Theme.WHITE);
		Draw.textR(g, Math.round(v * 100) + "%", Phone.W - 4, VOL_Y - 2, Theme.DIM);
		for (int i = 0; i <= 10; i++) {
			int x0 = VOL_X + VOL_W * i / 10 - VOL_W / 20;
			float to = i / 10f;
			hit(x0, VOL_Y - 6, VOL_W / 10 + 1, 15, () -> phone.music.deck.volume(to));
		}
		if (phone.live.live()) {
			Draw.circle(g, cx - 44, Phone.BOTTOM - 7, 2, Theme.RED);
			g.text("Your viewers hear this", cx - 39, Phone.BOTTOM - 11, Theme.SUB);
		}
	}

	private void small(Gfx g, int mx, int my, int cx, int cy, String icon, int color, Runnable action) {
		boolean hot = over(mx, my, cx - 9, cy - 9, 19, 19);
		if (hot) Draw.circle(g, cx, cy, 9, Theme.CARD);
		Icons.drawC(g, icon, cx, cy, color);
		hit(cx - 10, cy - 11, 21, 23, () -> {
			phone.click();
			action.run();
		});
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		Music m = phone.music;
		if (y >= SEEK_Y - 10 && y < SEEK_Y + 14) {
			long len = m.deck.lengthMs();
			m.deck.seek(len * Math.max(0, Math.min(SEEK_W, x - SEEK_X)) / SEEK_W);
		} else if (y >= VOL_Y - 10 && y < VOL_Y + 12) {
			m.deck.volume(Math.max(0, Math.min(VOL_W, x - VOL_X)) / (float) VOL_W);
		}
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.SPACE) {
			phone.music.toggle();
			return true;
		}
		if (k == Key.RIGHT) {
			phone.music.next();
			return true;
		}
		if (k == Key.LEFT) {
			phone.music.previous();
			return true;
		}
		return false;
	}
}
