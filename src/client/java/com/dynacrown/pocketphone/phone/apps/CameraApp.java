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
 * Photos and videos. The picture fills the whole screen, as on a real phone: it is what the
 * player looks at, as it is this very moment, without the phone in front of it. A photo is that
 * picture kept large; a video is the picture itself, taken every tick for up to twenty seconds.
 */
public final class CameraApp extends App {
	/** A video shorter than this is thrown away: it was a slip of the finger. */
	/** Half a second. */
	private static final int MIN_FRAMES = Clip.FPS / 2;
	/** Where the round button is, for the checks. */
	public static final int SHUTTER_X = Phone.W / 2, SHUTTER_Y = 188;
	/** The row with PHOTO and VIDEO. */
	public static final int MODES_Y = 154;

	private boolean selfie;
	private boolean video;
	private Clip.Maker filming;
	private int[] view;
	private int viewW, viewH;
	private int ticks;
	/** Ticks left of the white blink that says a photo was taken. */
	private int flash;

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

	/**
	 * How fine the picture in the viewfinder is. A video is filmed as it is shown. A photo is kept
	 * far larger than any screen, so its viewfinder is as fine as a phone's screen gets.
	 */
	public static int viewW(boolean video) {
		return video ? Clip.PW : Phone.W * 4;
	}

	public static int viewH(boolean video) {
		return video ? Clip.PH : Phone.H * 4;
	}

	private void look() {
		viewW = viewW(video);
		viewH = viewH(video);
		view = phone.host.viewPixels(viewW, viewH, selfie);
	}

	@Override
	public void opened() {
		look();
	}

	@Override
	public void tick() {
		// Every tick: the speed of a video, and of the viewfinder.
		ticks++;
		if (flash > 0) flash--;
		look();
		if (filming == null) return;
		if (view == null) {
			finish();
			return;
		}
		if (!filming.add(view, viewW, viewH) || filming.size() >= Clip.MAX_FRAMES) finish();
	}

	/** The round button: takes a photo, or starts and stops a video. */
	public void shutter() {
		if (!video) {
			phone.sound(Host.Sound.SHUTTER);
			flash = 3;
			phone.host.takePhoto(selfie);
		} else if (filming != null) {
			finish();
		} else if (view == null) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("No picture to film");
		} else {
			phone.sound(Host.Sound.SHUTTER);
			filming = new Clip.Maker();
			ticks = 0;
		}
	}

	private void finish() {
		Clip.Maker frames = filming;
		filming = null;
		if (frames == null) return;
		if (frames.size() < MIN_FRAMES) {
			phone.toast("Too short, not saved");
			return;
		}
		try {
			frames.save(Clip.dir(phone.host), phone.host.nowMillis());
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
		boolean rec = filming != null;
		// The picture: all of the screen.
		if (view != null) {
			g.image(view, viewW, viewH, 0, 0, Phone.W, Phone.H);
		} else {
			g.fill(0, 0, Phone.W, Phone.H, 0xFF12151A);
			BigIcon.draw(g, selfie ? "person" : "camera", Phone.W / 2, 84, 2, Theme.DIM);
			Draw.textC(g, "No picture here.", Phone.W / 2, 104, Theme.SUB);
			Draw.textC(g, "Photos still work.", Phone.W / 2, 114, Theme.SUB);
		}
		if (flash > 0) g.fill(0, 0, Phone.W, Phone.H, (flash * 70) << 24 | 0xFFFFFF);

		// Above the picture: the way back, and what the camera is doing.
		overlayBar(g, mx, my);
		if (rec) {
			String t = Clip.time(filmedMillis());
			int tw = g.textWidth(t);
			int x = Phone.W / 2 - (tw + 8) / 2;
			Draw.round(g, x - 4, 13, tw + 16, 12, 5, 0xC0D8362F);
			if (filming.size() / 5 % 2 == 0) Draw.circle(g, x + 2, 19, 2, Theme.WHITE);
			g.text(t, x + 8, 15, Theme.WHITE);
			// How much of the twenty seconds is used.
			g.fill(0, Phone.TOP, Phone.W, 2, 0x60000000);
			g.fill(0, Phone.TOP, Phone.W * filming.size() / Clip.MAX_FRAMES, 2, Theme.RED);
		} else {
			Draw.textC(g, selfie ? "SELFIE" : video ? "VIDEO" : "PHOTO", Phone.W / 2, 15, Theme.YELLOW);
		}

		// Below it: photo or video, and the round button.
		g.gradient(0, MODES_Y - 22, Phone.W, Phone.H - MODES_Y + 22, 0x00000000, 0xD0000000);
		int pw = 42;
		if (!rec) {
			for (int i = 0; i < 2; i++) {
				boolean on = video == (i == 1);
				int x = Phone.W / 2 - pw - 2 + i * (pw + 4);
				Draw.round(g, x, MODES_Y, pw, 13, 5, on ? (i == 1 ? Theme.RED : accent()) : 0x90101216);
				Draw.textC(g, i == 0 ? "PHOTO" : "VIDEO", x + pw / 2, MODES_Y + 3, on ? Theme.WHITE : 0xFFD0D4DC);
				boolean want = i == 1;
				hit(x, MODES_Y, pw, 13, () -> {
					if (filming != null || video == want) return;
					phone.click();
					video = want;
				});
			}
		}

		int by = SHUTTER_Y;
		int cx = SHUTTER_X;
		List<String> photos = phone.host.photos();
		if (!rec) {
			Draw.round(g, 14, by - 11, 22, 22, 5, 0xC0FFFFFF);
			if (!photos.isEmpty()) {
				int[] px = phone.host.photoPixels(photos.get(0), 10, 10);
				if (px != null) Draw.image(g, px, 10, 10, 15, by - 10, 2);
			} else {
				Draw.round(g, 15, by - 10, 20, 20, 4, 0xFF20242C);
				Icons.drawC(g, "photos", 25, by, Theme.DIM);
			}
			hit(10, by - 15, 30, 30, () -> {
				if (filming != null) return;
				phone.click();
				phone.launch(new GalleryApp(video));
			});
		}

		// White ring; inside it white for a photo, red for a video, a red square while filming.
		boolean hot = over(mx, my, cx - 17, by - 17, 34, 34);
		Draw.circle(g, cx, by, 16, Theme.WHITE);
		Draw.circle(g, cx, by, 14, 0xFF050607);
		if (rec) {
			Draw.round(g, cx - 6, by - 6, 13, 13, 3, hot ? Draw.lighten(Theme.RED, 0.15f) : Theme.RED);
		} else if (video) {
			Draw.circle(g, cx, by, 12, hot ? Draw.lighten(Theme.RED, 0.15f) : Theme.RED);
		} else {
			Draw.circle(g, cx, by, 12, hot ? 0xFFD8DCE4 : Theme.WHITE);
		}
		hit(cx - 17, by - 17, 34, 34, this::shutter);

		if (!rec) {
			Draw.circle(g, Phone.W - 25, by, 11, 0x90101216);
			Icons.drawC(g, "flip", Phone.W - 25, by, Theme.WHITE);
			hit(Phone.W - 40, by - 15, 30, 30, () -> {
				if (filming != null) return;
				phone.click();
				selfie = !selfie;
				look();
			});
		}
	}
}
