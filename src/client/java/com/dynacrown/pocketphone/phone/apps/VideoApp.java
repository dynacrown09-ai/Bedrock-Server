package com.dynacrown.pocketphone.phone.apps;

import java.nio.file.Path;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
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
		return confirm ? null : "trash";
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
		if (k == Key.M && clip != null && clip.hasSound()) {
			silent = !silent;
			return true;
		}
		return false;
	}

	private final com.dynacrown.pocketphone.phone.ClipSound sound = new com.dynacrown.pocketphone.phone.ClipSound();
	private boolean silent;

	/** Whether the video that plays has sound, and whether it is silenced. For the checks. */
	public boolean hasSound() {
		return clip != null && clip.hasSound();
	}

	public boolean silent() {
		return silent;
	}

	public void silent(boolean on) {
		silent = on;
	}

	/** Samples of the video's sound played so far. */
	public long soundPlayed() {
		return sound.played();
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	/** Where a tap on the question "Delete video?" says yes, for the checks. */
	public static final int DELETE_Y = 118;

	@Override
	public void render(Gfx g, int mx, int my) {
		if (failed) {
			g.fill(0, 0, Phone.W, Phone.H, Theme.BG);
			empty(g, "camera", "Cannot play this video", "The file is missing or damaged.");
			overlayBar(g, mx, my);
			return;
		}
		advance();
		sound.at(phone, clip, pos, !paused && !confirm && !silent);
		// The video: all of the screen. One that lies on its side keeps its shape, on black.
		wholeScreen(g, clip.frames.get(frame()), clip.w, clip.h, 0);
		hit(0, Phone.TOP, Phone.W, Phone.BOTTOM - Phone.TOP, () -> {
			if (confirm) return;
			phone.click();
			toggle();
		});
		if (paused && !confirm) {
			Draw.circle(g, Phone.W / 2, Phone.H / 2, 13, 0xC0000000);
			playMark(g, Phone.W / 2 - 3, Phone.H / 2 - 5, Theme.WHITE);
		}
		overlayBar(g, mx, my);

		// Below: how far it is.
		g.gradient(0, Phone.BOTTOM - 34, Phone.W, Phone.H - Phone.BOTTOM + 34, 0x00000000, 0xC0000000);
		int y = Phone.BOTTOM - 16;
		g.text(Clip.time(pos), 6, y, Theme.WHITE);
		Draw.textR(g, Clip.time(clip.millis()), Phone.W - 6, y, 0xFFD0D4DC);
		y += 10;
		g.fill(6, y, Phone.W - 12, 2, 0x60FFFFFF);
		g.fill(6, y, Math.max(1, (Phone.W - 12) * (frame() + 1) / clip.frames.size()), 2, Theme.WHITE);
		// A video with sound: the loudspeaker, to silence it and to hear it again. M does the same.
		if (clip.hasSound() && !confirm) {
			int sx = Phone.W / 2, sy = Phone.BOTTOM - 13;
			Draw.circle(g, sx, sy, 8, silent ? Theme.WHITE : 0xA0101216);
			Icons.drawC(g, "speaker", sx, sy, silent ? 0xFF14161B : Theme.WHITE);
			if (silent) g.fill(sx - 6, sy, 13, 1, Theme.RED);
			hit(sx - 11, sy - 11, 22, 22, () -> {
				phone.click();
				silent = !silent;
			});
		}

		if (confirm) {
			g.fill(0, 0, Phone.W, Phone.H, 0x90000000);
			int cy = DELETE_Y - 34;
			Draw.round(g, 13, cy, Phone.W - 26, 64, 7, Theme.CARD);
			Draw.textC(g, "Delete video?", Phone.W / 2, cy + 8, Theme.TEXT);
			Draw.textC(g, "It cannot be undone.", Phone.W / 2, cy + 19, Theme.SUB);
			int bw = (Phone.W - 26 - 15) / 2;
			button(g, mx, my, 18, DELETE_Y, bw, 16, "Keep", Theme.CARD_HI, Theme.TEXT, () -> confirm = false);
			button(g, mx, my, 18 + bw + 5, DELETE_Y, bw, 16, "Delete", Theme.RED, Theme.WHITE, this::onAction);
		}
	}

	/** A small "play" triangle with its top-left corner at x, y. */
	static void playMark(Gfx g, int x, int y, int color) {
		for (int i = 0; i < 5; i++) g.fill(x + i, y + i, 1, 10 - 2 * i, color);
	}
}
