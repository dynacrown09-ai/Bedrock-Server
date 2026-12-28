package com.dynacrown.pocketphone.phone.apps;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Photos and videos. The viewfinder shows what the player is looking at, live but small; a
 * photo is a full screenshot taken by the game, a video is the viewfinder picture itself, ten
 * times a second for up to twenty seconds.
 */
public final class CameraApp extends App {
	/** A video shorter than this is thrown away: it was a slip of the finger. */
	private static final int MIN_FRAMES = 5;
	private static final int VX = (Phone.W - Clip.W * 2) / 2;
	private static final int VY = 38;

	private boolean selfie;
	private boolean video;
	private List<int[]> filming;
	private int[] view;
	private int ticks;

	@Override
	public String title() {
		return "Camera";
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	public boolean recording() {
		return filming != null;
	}

	/** Seconds filmed so far, in tenths. */
	public int filmedMillis() {
		return filming == null ? 0 : filming.size() * 1000 / Clip.FPS;
	}

	public void videoMode(boolean on) {
		if (filming == null) video = on;
	}

	@Override
	public void opened() {
		view = phone.host.viewPixels(Clip.W, Clip.H, selfie);
	}

	@Override
	public void tick() {
		// Every second tick: that is the speed of a video, and plenty for a viewfinder.
		if (++ticks % 2 != 0 && view != null) return;
		view = phone.host.viewPixels(Clip.W, Clip.H, selfie);
		if (filming == null) return;
		if (view == null) {
			finish();
			return;
		}
		filming.add(view.clone());
		if (filming.size() >= Clip.MAX_FRAMES) finish();
	}

	/** The round button: takes a photo, or starts and stops a video. */
	public void shutter() {
		if (!video) {
			phone.sound(Host.Sound.SHUTTER);
			phone.host.takePhoto(selfie);
		} else if (filming != null) {
			finish();
		} else if (view == null) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("No picture to film");
		} else {
			phone.sound(Host.Sound.SHUTTER);
			filming = new ArrayList<>();
			ticks = 0;
		}
	}

	private void finish() {
		List<int[]> frames = filming;
		filming = null;
		if (frames == null) return;
		if (frames.size() < MIN_FRAMES) {
			phone.toast("Too short, not saved");
			return;
		}
		try {
			Clip.save(Clip.dir(phone.host), phone.host.nowMillis(), frames);
			phone.sound(Host.Sound.SHUTTER);
			phone.toast("Video saved, " + Clip.time(frames.size() * 1000L / Clip.FPS));
		} catch (IOException e) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Could not save video");
		}
	}

	@Override
	public void closed() {
		finish();
	}

	@Override
	public boolean back() {
		if (filming == null) return false;
		finish();
		return true;
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.SPACE || k == Key.ENTER) {
			shutter();
			return true;
		}
		return false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		g.fill(0, 0, Phone.W, Phone.H, 0xFF050607);
		boolean rec = filming != null;
		Icons.draw(g, "back", 7, 17, Theme.WHITE);
		hit(0, 11, 24, 18, () -> {
			phone.click();
			phone.back();
		});
		if (rec) {
			String t = Clip.time(filmedMillis());
			int tw = g.textWidth(t);
			int x = Phone.W / 2 - (tw + 8) / 2;
			if (filming.size() / 5 % 2 == 0) Draw.circle(g, x + 2, 20, 2, Theme.RED);
			g.text(t, x + 8, 17, Theme.WHITE);
		} else {
			Draw.textC(g, selfie ? "SELFIE" : video ? "VIDEO" : "PHOTO", Phone.W / 2, 17, Theme.YELLOW);
		}

		// Viewfinder.
		int vw = Clip.W * 2, vh = Clip.H * 2;
		g.fill(VX - 2, VY - 2, vw + 4, vh + 4, rec ? Theme.RED : 0xFF1B1F27);
		if (view != null) {
			Draw.image(g, view, Clip.W, Clip.H, VX, VY, 2);
		} else {
			g.fill(VX, VY, vw, vh, 0xFF12151A);
			BigIcon.draw(g, selfie ? "person" : "camera", Phone.W / 2, VY + 16, 2, Theme.DIM);
			Draw.textC(g, "No picture here.", Phone.W / 2, VY + 34, Theme.SUB);
			Draw.textC(g, "Photos still work.", Phone.W / 2, VY + 44, Theme.SUB);
		}
		int c = 0xB0FFFFFF;
		int l = 7;
		g.fill(VX + 4, VY + 4, l, 1, c);
		g.fill(VX + 4, VY + 4, 1, l, c);
		g.fill(VX + vw - 4 - l, VY + 4, l, 1, c);
		g.fill(VX + vw - 5, VY + 4, 1, l, c);
		g.fill(VX + 4, VY + vh - 5, l, 1, c);
		g.fill(VX + 4, VY + vh - 4 - l, 1, l, c);
		g.fill(VX + vw - 4 - l, VY + vh - 5, l, 1, c);
		g.fill(VX + vw - 5, VY + vh - 4 - l, 1, l, c);

		// How much of the twenty seconds is used.
		int y = VY + vh + 8;
		if (video) {
			g.fill(VX, y, vw, 3, Theme.CARD_HI);
			if (rec) g.fill(VX, y, vw * filming.size() / Clip.MAX_FRAMES, 3, Theme.RED);
		}
		y += 9;
		String line = rec ? "Filming, up to " + Clip.time(Clip.MAX_SECONDS * 1000L)
				: video ? "Films up to " + Clip.MAX_SECONDS + " seconds"
				: "Tap to take a photo";
		Draw.textC(g, line, Phone.W / 2, y, rec ? Theme.TEXT : Theme.SUB);

		// Photo or video.
		y += 16;
		int pw = 46;
		for (int i = 0; i < 2; i++) {
			boolean on = video == (i == 1);
			int x = Phone.W / 2 - pw - 2 + i * (pw + 4);
			Draw.round(g, x, y, pw, 14, 5, on ? (i == 1 ? Theme.RED : accent()) : Theme.CARD);
			Draw.textC(g, i == 0 ? "PHOTO" : "VIDEO", x + pw / 2, y + 4, on ? Theme.WHITE : rec ? Theme.DIM : Theme.SUB);
			boolean want = i == 1;
			hit(x, y, pw, 14, () -> {
				if (filming != null || video == want) return;
				phone.click();
				video = want;
			});
		}

		// Controls.
		int by = 180;
		int cx = Phone.W / 2;
		List<String> photos = phone.host.photos();
		Draw.round(g, 14, by - 11, 22, 22, 5, Theme.CARD_HI);
		if (!photos.isEmpty()) {
			int[] px = phone.host.photoPixels(photos.get(0), 9, 9);
			if (px != null) Draw.image(g, px, 9, 9, 16, by - 9, 2);
		} else {
			Icons.drawC(g, "photos", 25, by, Theme.DIM);
		}
		hit(10, by - 15, 30, 30, () -> {
			if (filming != null) return;
			phone.click();
			phone.launch(new GalleryApp(video));
		});

		boolean hot = over(mx, my, cx - 16, by - 16, 32, 32);
		Draw.circle(g, cx, by, 15, Theme.WHITE);
		Draw.circle(g, cx, by, 13, 0xFF050607);
		if (rec) {
			Draw.round(g, cx - 6, by - 6, 13, 13, 3, hot ? Draw.lighten(Theme.RED, 0.15f) : Theme.RED);
		} else if (video) {
			Draw.circle(g, cx, by, 11, hot ? Draw.lighten(Theme.RED, 0.15f) : Theme.RED);
		} else {
			Draw.circle(g, cx, by, 11, hot ? 0xFFD8DCE4 : Theme.WHITE);
		}
		hit(cx - 16, by - 16, 32, 32, this::shutter);

		Draw.circle(g, Phone.W - 25, by, 11, Theme.CARD_HI);
		Icons.drawC(g, "flip", Phone.W - 25, by, rec ? Theme.DIM : Theme.WHITE);
		hit(Phone.W - 40, by - 15, 30, 30, () -> {
			if (filming != null) return;
			phone.click();
			selfie = !selfie;
			view = phone.host.viewPixels(Clip.W, Clip.H, selfie);
		});
		int videos = Clip.list(Clip.dir(phone.host)).size();
		String count = video ? videos + (videos == 1 ? " video" : " videos") : photos.size() + (photos.size() == 1 ? " photo" : " photos");
		Draw.textC(g, count, cx, by + 22, Theme.DIM);
	}
}
