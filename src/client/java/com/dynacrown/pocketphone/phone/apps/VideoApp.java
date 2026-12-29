package com.dynacrown.pocketphone.phone.apps;

import java.nio.file.Path;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** Plays one video from the Photos app, over and over until it is paused. */
public final class VideoApp extends App {
	private final String name;
	private Clip clip;
	private boolean failed;
	private boolean paused;
	private boolean confirm;
	/** Where in the video we are, in milliseconds, and when that was last worked out. */
	private long pos;
	private long at = -1;

	public VideoApp(String name) {
		this.name = name;
	}

	@Override
	public String title() {
		return confirm ? "Delete video?" : "Video";
	}

	@Override
	public String usageName() {
		return "Photos";
	}

	@Override
	public String action() {
		return confirm ? "check" : "trash";
	}

	@Override
	public void onAction() {
		if (!confirm) {
			confirm = true;
			paused = true;
			return;
		}
		if (!Clip.delete(Clip.dir(phone.host), name)) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Could not delete");
		}
		phone.pop();
	}

	@Override
	public boolean back() {
		if (!confirm) return false;
		confirm = false;
		return true;
	}

	@Override
	public void opened() {
		clip = Clip.load(Clip.dir(phone.host), name);
		failed = clip == null;
	}

	/** The picture being shown, counted from 0. */
	public int frame() {
		if (clip == null) return 0;
		return (int) Math.min(clip.frames.size() - 1, pos * clip.fps / 1000);
	}

	public boolean paused() {
		return paused;
	}

	public void toggle() {
		paused = !paused;
	}

	private void advance() {
		long now = phone.host.nowMillis();
		if (at >= 0 && !paused && clip != null) {
			long step = Math.max(0, Math.min(1000, now - at));
			pos = (pos + step) % Math.max(1, clip.millis());
		}
		at = now;
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.SPACE || k == Key.ENTER) {
			toggle();
			return true;
		}
		return false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (failed) {
			empty(g, "camera", "Cannot play this video", "The file is missing or damaged.");
			return;
		}
		advance();
		// The room on the screen; the video itself has two pixels for each of the screen's.
		int vw = Clip.W, vh = Clip.H;
		int x = (Phone.W - vw) / 2;
		int y = Phone.TOP + 10;
		g.fill(x - 2, y - 2, vw + 4, vh + 4, Theme.CARD_HI);
		g.image(clip.frames.get(frame()), clip.w, clip.h, x, y, vw, vh);
		if (paused) {
			Draw.circle(g, Phone.W / 2, y + vh / 2, 11, 0xC0000000);
			playMark(g, Phone.W / 2 - 3, y + vh / 2 - 5, Theme.WHITE);
		}
		hit(x, y, vw, vh, () -> {
			phone.click();
			toggle();
		});

		y += vh + 8;
		g.fill(x, y, vw, 3, Theme.CARD_HI);
		g.fill(x, y, Math.max(1, vw * (frame() + 1) / clip.frames.size()), 3, accent());
		y += 9;
		g.text(Clip.time(pos), x, y, Theme.TEXT);
		Draw.textR(g, Clip.time(clip.millis()), x + vw, y, Theme.SUB);

		y += 16;
		int bw = (Phone.W - 14) / 2;
		button(g, mx, my, 5, y, bw, 16, paused ? "Play" : "Pause", accent(), Theme.WHITE, this::toggle);
		button(g, mx, my, 9 + bw, y, bw, 16, "Restart", Theme.CARD, Theme.TEXT, () -> {
			pos = 0;
			paused = false;
		});

		y += 26;
		long kb = Math.max(1, (Clip.size(Clip.dir(phone.host), name) + 512) / 1024);
		Draw.textC(g, clip.frames.size() + " pictures, " + kb + " KB", Phone.W / 2, y, Theme.SUB);
		y += 14;
		for (String l : Draw.wrap(g, "Videos stay on this phone, in the pocketphone/videos folder of your game.", Phone.W - 16)) {
			Draw.textC(g, l, Phone.W / 2, y, Theme.DIM);
			y += 10;
		}
	}

	/** A small "play" triangle with its top-left corner at x, y. */
	static void playMark(Gfx g, int x, int y, int color) {
		for (int i = 0; i < 5; i++) g.fill(x + i, y + i, 1, 10 - 2 * i, color);
	}
}
