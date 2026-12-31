package com.dynacrown.pocketphone.preview;

import java.awt.image.BufferedImage;
import java.nio.file.Path;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;

/** The phone plus the pretend game around it, rendered to an image. */
final class Sim {
	static final int MARGIN = 9;
	/** Size of the picture in phone pixels. */
	static final int VW = Phone.W + 2 * Phone.BEZEL + 2 * MARGIN;
	static final int VH = Phone.H + 2 * Phone.BEZEL + 2 * MARGIN;
	static final int OX = MARGIN + Phone.BEZEL;
	static final int OY = MARGIN + Phone.BEZEL;

	final FakeHost host;
	final Phone phone;
	final int scale;
	boolean open;
	int reopenIn = -1;
	int flash;
	int lastRects;

	Sim(Path dataDir, int scale) {
		this(dataDir, scale, false);
	}

	/** With {@code signInFirst}, the phone starts as a new one: it has to sign in to Dyna Cloud. */
	Sim(Path dataDir, int scale, boolean signInFirst) {
		this.scale = scale;
		host = new FakeHost(dataDir, signInFirst);
		phone = new Phone(host);
		// Checks and pictures want the same screen every time; the page turns the sliding back on.
		phone.motion = false;
		phone.connected();
		pump();
	}

	/** Fills the phone with a few waypoints and notes, unless it already has some. */
	void demoData() {
		Store s = phone.store;
		if (!s.notes.isEmpty() || !s.waypoints("preview").isEmpty()) return;
		String[][] wps = {{"Home", "128", "71", "-342"}, {"Village", "412", "68", "-120"}, {"Mineshaft", "-88", "24", "-510"}, {"Nether portal", "140", "70", "-300"}};
		for (int i = 0; i < wps.length; i++) {
			Store.Waypoint w = new Store.Waypoint();
			w.name = wps[i][0];
			w.x = Integer.parseInt(wps[i][1]);
			w.y = Integer.parseInt(wps[i][2]);
			w.z = Integer.parseInt(wps[i][3]);
			w.color = i;
			s.waypoints("preview").add(w);
		}
		long now = host.nowMillis();
		// A week of screen time, so the Screen Time app has something to show.
		String[] apps = {"DynaBook", "Messages", "Brick Breaker", "Munch", "GPS", "Camera", "Notes", "Home screen"};
		int[][] minutes = {
			{14, 9, 6, 0, 4, 2, 1, 3}, {22, 12, 0, 11, 2, 0, 3, 4}, {8, 5, 15, 9, 6, 3, 0, 2}, {30, 16, 8, 12, 3, 4, 2, 5},
			{11, 7, 0, 5, 9, 1, 2, 3}, {19, 10, 12, 16, 2, 5, 1, 4}, {9, 6, 7, 4, 2, 1, 1, 2},
		};
		for (int d = 0; d < minutes.length; d++) {
			long when = now - (minutes.length - 1 - d) * 86_400_000L;
			for (int a = 0; a < apps.length; a++) s.usage.add(when, apps[a], minutes[d][a] * 60_000L + (a * 7 + d * 13) % 50 * 1000L);
			for (int k = 0; k < 4 + (d * 3) % 5; k++) s.usage.pickup(when);
			for (int k = 0; k < 2 + (d * 5) % 4; k++) s.usage.alert(when);
		}
		String[] texts = {
			"Shopping list\n16 iron, 8 redstone, 3 glass panes\nfood for the trip",
			"Base coordinates\nMain base 128 71 -342\nFarm is across the river",
			"Ideas\nGlass dome over the storage room",
		};
		long[] ages = {20 * 60_000L, 5 * 3600_000L, 3 * 86400_000L};
		for (int i = 0; i < texts.length; i++) {
			Store.Note n = new Store.Note();
			n.text = texts[i];
			n.time = now - ages[i];
			s.notes.add(n);
		}
	}

	void openPhone() {
		if (open) return;
		open = true;
		phone.open();
	}

	void closePhone() {
		if (!open) return;
		open = false;
		phone.close();
	}

	/**
	 * A key, as the game hands it on. With the phone in the pocket only S is heard, and only
	 * while a video call is on: it takes the phone out as large as the window.
	 */
	void key(Key k) {
		if (open) {
			phone.key(k);
			pump();
		} else if (k == Key.S && phone.callInPocket() && reopenIn < 0) {
			openPhone();
			phone.fillFromPocket();
		} else if (phone.pocketKey(k)) {
			pump();
		}
	}

	/** Where the small picture of a call sits while the phone is in the pocket: the corner of the window. */
	static final int POCKET_X = 5, POCKET_Y = 5;

	/**
	 * The game's window as the game lays it out, {@code w} phone pixels wide: the phone with the
	 * world behind it; put away, the world and the small picture of a running video call in the
	 * corner; filling the window, the display alone, as high as the window is.
	 */
	BufferedImage window(int w) {
		boolean large = open && phone.filling();
		int h = large ? Phone.H : VH;
		ImageGfx g = new ImageGfx(w * scale, h * scale, scale);
		if (large) {
			int left = (w - Phone.W) / 2;
			g.origin(left, 0);
			phone.room(left, 0);
			phone.render(g, -100, -100);
		} else if (open) {
			g.origin((w - Phone.W) / 2, OY);
			phone.room(Phone.BEZEL, Phone.BEZEL);
			phone.render(g, -100, -100);
		} else {
			g.fill(w / 2 - 4, h / 2, 9, 1, 0xC0FFFFFF);
			g.fill(w / 2, h / 2 - 4, 1, 9, 0xC0FFFFFF);
			g.origin(POCKET_X, POCKET_Y);
			phone.renderPocket(g);
		}
		g.origin(0, 0);
		g.finish();
		int[] back = new int[w * h];
		host.world.render(back, w, h, host.px, host.pz, host.yawDeg, World.dimOf(host.dim), host.clock, host.raining());
		BufferedImage img = new BufferedImage(w * scale, h * scale, BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < h * scale; y++) {
			for (int x = 0; x < w * scale; x++) {
				int c = g.px[y * g.width + x];
				img.setRGB(x, y, c == ImageGfx.KEY ? back[y / scale * w + x / scale] : c);
			}
		}
		return img;
	}

	private void pump() {
		String p;
		while ((p = host.poll()) != null) phone.onPacket(p);
		if (host.wantClose) {
			host.wantClose = false;
			closePhone();
		}
		if (host.wantOpen) {
			host.wantOpen = false;
			openPhone();
		}
		if (host.photoRequested) {
			// As in the game: the picture is the world without the phone, taken while the phone stays up.
			host.photoRequested = false;
			host.addPhoto();
		}
	}

	void tick() {
		host.tick();
		phone.tick();
		pump();
		if (flash > 0) flash--;
		if (reopenIn >= 0 && reopenIn-- == 0) {
			host.addPhoto();
			open = true;
			phone.reopen();
		}
	}

	/** Pointer position in phone pixels from a position in image pixels. */
	int px(double imageX) {
		return (int) Math.floor(imageX / scale) - OX;
	}

	int py(double imageY) {
		return (int) Math.floor(imageY / scale) - OY;
	}

	private ImageGfx surface;

	BufferedImage render(int mx, int my) {
		return wide(mx, my, VW);
	}

	/** A picture of the phone with {@code w} pixels of world behind it (before enlarging). */
	BufferedImage wide(int mx, int my, int w) {
		int[] px = renderPixels(mx, my);
		int[] small = px;
		if (scale != 1) {
			small = new int[VW * VH];
			for (int y = 0; y < VH; y++) {
				for (int x = 0; x < VW; x++) small[y * VW + x] = px[y * scale * surface.width + x * scale];
			}
		}
		int[] back = stage(small, w);
		BufferedImage img = new BufferedImage(w * scale, VH * scale, BufferedImage.TYPE_INT_RGB);
		int left = (w - VW) / 2;
		for (int y = 0; y < VH * scale; y++) {
			for (int x = 0; x < w * scale; x++) {
				int sx = x - left * scale;
				int c = sx >= 0 && sx < surface.width ? px[y * surface.width + sx] : ImageGfx.KEY;
				img.setRGB(x, y, c == ImageGfx.KEY ? back[y / scale * w + x / scale] : c);
			}
		}
		return img;
	}

	/**
	 * Draws one frame and returns its pixels (0xFFRRGGBB, {@code VW*scale} wide). The array is
	 * reused for the next frame, so callers that keep it must copy it.
	 */
	/** For tests: draws a frame and tells whether some text on the screen contains {@code part}. */
	/** For tests: everything written on the screen right now. */
	java.util.List<String> texts() {
		if (surface == null) renderPixels(-100, -100);
		java.util.List<String> heard = new java.util.ArrayList<>();
		surface.heard = heard;
		try {
			renderPixels(-100, -100);
		} finally {
			surface.heard = null;
		}
		return heard;
	}

	boolean textDrawn(String part) {
		if (surface == null) renderPixels(-100, -100);
		java.util.List<String> heard = new java.util.ArrayList<>();
		surface.heard = heard;
		try {
			renderPixels(-100, -100);
		} finally {
			surface.heard = null;
		}
		for (String s : heard) {
			if (s.contains(part)) return true;
		}
		return false;
	}

	int[] renderPixels(int mx, int my) {
		if (surface == null) surface = new ImageGfx(VW * scale, VH * scale, scale);
		ImageGfx g = surface;
		g.reset();
		if (open) {
			g.origin(OX, OY);
			// Filling the window, the display keeps its place here and the frame makes way: the page enlarges it.
			phone.room(OX, OY);
			int before = g.rects;
			phone.render(g, mx, my);
			lastRects = g.rects - before;
			g.origin(0, 0);
		} else {
			// Crosshair and hotbar, so it reads as "back in the game".
			g.fill(VW / 2 - 4, VH / 2, 9, 1, 0xC0FFFFFF);
			g.fill(VW / 2, VH / 2 - 4, 1, 9, 0xC0FFFFFF);
			int hw = 9 * 14;
			g.fill(VW / 2 - hw / 2, VH - 20, hw, 16, 0xA0000000);
			for (int i = 0; i <= 9; i++) g.fill(VW / 2 - hw / 2 + i * 14, VH - 20, 1, 16, 0x60FFFFFF);
			Draw.textC(g, "Phone closed", VW / 2, VH / 2 + 14, 0xFFFFFFFF);
			Draw.textC(g, "Click to open it again", VW / 2, VH / 2 + 25, 0xD0FFFFFF);
			if (phone.pocketShows()) {
				g.origin(POCKET_X, POCKET_Y);
				phone.renderPocket(g);
				g.origin(0, 0);
			}
			if (host.alertTicks > 0) {
				// The game's notice is top right; this window is narrow, so here it goes under what the pocket shows.
				int ay = phone.pocketShows() ? (phone.callInPocket() ? Phone.POCKET_H + 14 : 58) : 4;
				g.fill(VW - 112, ay, 108, 28, 0xF0202020);
				g.fill(VW - 112, ay, 108, 1, 0xFF6A6A6A);
				g.text(Draw.fit(g, host.alertTitle, 100), VW - 108, ay + 5, 0xFFFFDD55);
				g.text(Draw.fit(g, host.alertBody == null ? "" : host.alertBody, 100), VW - 108, ay + 16, 0xFFFFFFFF);
			}
			if (flash > 0) g.fill(0, 0, VW, VH, Draw.alpha(0xFFFFFFFF, flash * 40));
		}
		g.finish();
		return g.px;
	}

	/**
	 * Puts the world behind a picture from {@link #renderPixels}, the way the page does it in the
	 * browser. {@code px} is {@code VW*VH} pixels; the world is drawn {@code w} wide, with the phone
	 * view in the middle. Returns {@code w*VH} pixels.
	 */
	int[] stage(int[] px, int w) {
		int[] out = new int[w * VH];
		host.world.render(out, w, VH, host.px, host.pz, host.yawDeg, World.dimOf(host.dim), host.clock, host.raining());
		int left = (w - VW) / 2;
		for (int y = 0; y < VH; y++) {
			for (int x = 0; x < w; x++) {
				int sx = x - left;
				int c = sx >= 0 && sx < VW ? px[y * VW + sx] : ImageGfx.KEY;
				out[y * w + x] = c == ImageGfx.KEY ? 0xFF000000 | out[y * w + x] : c;
			}
		}
		return out;
	}
}
