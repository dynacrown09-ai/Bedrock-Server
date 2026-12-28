package com.dynacrown.pocketphone.preview;

import java.awt.image.BufferedImage;
import java.nio.file.Path;

import com.dynacrown.pocketphone.phone.Draw;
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
		this.scale = scale;
		host = new FakeHost(dataDir);
		phone = new Phone(host);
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

	private void pump() {
		String p;
		while ((p = host.poll()) != null) phone.onPacket(p);
		if (host.wantClose) {
			host.wantClose = false;
			closePhone();
		}
		if (host.photoRequested) {
			host.photoRequested = false;
			closePhone();
			flash = 6;
			reopenIn = 14;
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
			phone.open();
			phone.unlock();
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
		int[] px = renderPixels(mx, my);
		BufferedImage img = new BufferedImage(surface.width, surface.height, BufferedImage.TYPE_INT_RGB);
		img.setRGB(0, 0, surface.width, surface.height, px, 0, surface.width);
		return img;
	}

	/**
	 * Draws one frame and returns its pixels (0xFFRRGGBB, {@code VW*scale} wide). The array is
	 * reused for the next frame, so callers that keep it must copy it.
	 */
	int[] renderPixels(int mx, int my) {
		if (surface == null) surface = new ImageGfx(VW * scale, VH * scale, scale);
		ImageGfx g = surface;
		g.reset();
		world(g);
		if (open) {
			g.fill(0, 0, VW, VH, 0x90101010);
			g.origin(OX, OY);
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
			if (host.alertTicks > 0) {
				g.fill(VW - 112, 4, 108, 28, 0xF0202020);
				g.fill(VW - 112, 4, 108, 1, 0xFF6A6A6A);
				g.text(Draw.fit(g, host.alertTitle, 100), VW - 108, 9, 0xFFFFDD55);
				g.text(Draw.fit(g, host.alertBody == null ? "" : host.alertBody, 100), VW - 108, 20, 0xFFFFFFFF);
			}
			if (flash > 0) g.fill(0, 0, VW, VH, Draw.alpha(0xFFFFFFFF, flash * 40));
		}
		return g.px;
	}

	/** Simple stand-in for the game world behind the phone. */
	private void world(ImageGfx g) {
		boolean night = phone.night();
		boolean rain = host.raining();
		int top, bottom, ground;
		switch (host.dim) {
			case "minecraft:the_nether" -> {
				top = 0xFF2A0808;
				bottom = 0xFF5A1410;
				ground = 0xFF3A1010;
			}
			case "minecraft:the_end" -> {
				top = 0xFF07040F;
				bottom = 0xFF1A0E2A;
				ground = 0xFFC9CA8E;
			}
			default -> {
				top = rain ? 0xFF4A5566 : night ? 0xFF060A1E : 0xFF6FA8F5;
				bottom = rain ? 0xFF76808F : night ? 0xFF1A1F3C : 0xFFBFDCFF;
				ground = night ? 0xFF1F4A22 : 0xFF4E9A3F;
			}
		}
		g.gradient(0, 0, VW, VH, top, bottom);
		for (int x = 0; x < VW; x += 4) {
			double t = (x + host.yawDeg * 2) / 40.0;
			int h = (int) (VH * (0.58 + 0.05 * Math.sin(t) + 0.03 * Math.sin(t * 2.3 + 1)));
			h -= h % 4;
			g.fill(x, h, 4, VH - h, ground);
			g.fill(x, h + 4, 4, VH - h - 4, Draw.darken(ground, 0.25f));
		}
		if (rain) {
			for (int i = 0; i < 40; i++) {
				int x = (i * 37 + (int) host.tick * 3) % VW;
				int y = (i * 53 + (int) host.tick * 11) % VH;
				g.fill(x, y, 1, 5, 0x809FC4FF);
			}
		}
	}
}
