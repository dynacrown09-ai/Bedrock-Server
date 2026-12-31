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
import com.dynacrown.pocketphone.phone.Voice;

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
	/** Where the microphone's button is, for the checks: top right, in VIDEO mode. */
	public static final int MIC_X = Phone.W - 14, MIC_Y = 19;
	/** The player's choice: a video without their voice. It can be changed while filming. */
	private boolean micOff;
	/** True while this video has the microphone switched on: only while it is filmed with the voice. */
	private boolean micOn;
	/** The microphone was asked for and is not there; asked again when the button is pressed. */
	private boolean micFailed;
	/** This video has heard the microphone: it gets sound. */
	private boolean voiced;
	private final short[] heard = new short[Voice.FRAME * 6];
	private int have;
	private final int[] squeeze = new int[2];
	private float level;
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

	/** True when the next video, or the one being filmed, is without the player's voice. */
	public boolean muted() {
		return micOff;
	}

	/** The microphone's button, and M: with your voice, or without. Also while filming. */
	public void toggleMute() {
		micOff = !micOff;
		micFailed = false;
		level = 0;
	}

	/** True when a video is being filmed with the voice and this computer has no microphone for it. */
	public boolean noMic() {
		return filming != null && !micOff && micFailed;
	}

	/** True while a video is being filmed and the microphone is heard for it (muted or not). */
	public boolean hasMic() {
		return micOn;
	}

	/** How loud the microphone hears the player while filming, 0 to 1; 0 while muted. */
	public float level() {
		return level;
	}

	/** How long a video may get, in pictures: twenty seconds, for an admin a minute. */
	public int mostFrames() {
		return filming != null ? filming.most() : phone.filmFrames();
	}

	/**
	 * What the microphone heard since the last tick goes into the video, squeezed as the sound of
	 * a call is. The microphone is on only while the video wants the player's voice: muted, it is
	 * switched off, and silence is kept in the voice's place so that sound and pictures stay in
	 * step when the voice comes back. A video that never heard the microphone has no sound at all.
	 */
	private void listen() {
		boolean want = !micOff && !phone.calls.showing() && !phone.recorder.recording() && !phone.live.live();
		if (want && !micOn && !micFailed) {
			micOn = phone.host.mic(true);
			micFailed = !micOn;
			have = 0;
			// What was filmed without the voice is silent.
			if (micOn) quiet(Clip.Maker.soundFor(filming.size()));
		} else if (!want && micOn) {
			micOn = false;
			phone.host.mic(false);
			have = 0;
		}
		if (!micOn) {
			if (voiced) quiet(Clip.Maker.soundFor(filming.size()));
			return;
		}
		while (true) {
			int got = phone.host.micRead(heard, have, heard.length - have);
			if (got <= 0) break;
			have += got;
			int at = 0;
			for (; have - at >= Voice.FRAME; at += Voice.FRAME) {
				long sum = 0;
				for (int i = at; i < at + Voice.FRAME; i++) sum += (long) heard[i] * heard[i];
				level = Math.max(level, (float) Math.min(1, Math.sqrt(sum / (double) Voice.FRAME) / 6000));
				// More than the pictures have room for (the game stood still a moment) is dropped.
				if (filming.sound(Voice.encode(heard, at, squeeze))) voiced = true;
			}
			System.arraycopy(heard, at, heard, 0, have - at);
			have -= at;
			if (got < Voice.FRAME) break;
		}
		// A microphone that fell behind: silence fills the gap, the pictures do not wait.
		if (voiced) quiet(Clip.Maker.soundFor(filming.size()) - 5);
	}

	/** Silence, until the video has {@code packets} packets of sound. */
	private void quiet(int packets) {
		short[] none = null;
		while (filming.soundSize() < packets) {
			if (none == null) none = new short[Voice.FRAME];
			if (!filming.sound(Voice.encode(none, 0, squeeze))) break;
			voiced |= micOn;
		}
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
		level *= 0.7f;
		if (filming == null) return;
		// A call takes the phone and the microphone: what was filmed so far is kept.
		if (view == null || phone.calls.showing()) {
			finish();
			return;
		}
		boolean added = filming.add(view, viewW, viewH);
		listen();
		if (!added || filming.size() >= filming.most()) finish();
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
			filming = new Clip.Maker(phone.filmFrames());
			ticks = 0;
			// The microphone comes on with the first picture, unless the video is to be without the voice.
			micOn = false;
			micFailed = false;
			voiced = false;
			have = 0;
			squeeze[0] = 0;
			squeeze[1] = 0;
			level = 0;
		}
	}

	private void finish() {
		Clip.Maker frames = filming;
		// The sound ends where the pictures end.
		if (frames != null && voiced) quiet(Clip.Maker.soundFor(frames.size()));
		filming = null;
		if (micOn) {
			micOn = false;
			// A call that began meanwhile has the microphone now.
			if (!phone.calls.showing()) phone.host.mic(false);
		}
		level = 0;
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

	/** A call or another page in front: what was filmed so far is kept, and the microphone is let go. */
	@Override
	public void covered() {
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
		if (k == Key.M && video) {
			phone.click();
			toggleMute();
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
			// How much of the twenty seconds (an admin's minute) is used.
			g.fill(0, Phone.TOP, Phone.W, 2, 0x60000000);
			g.fill(0, Phone.TOP, Phone.W * filming.size() / filming.most(), 2, Theme.RED);
		} else {
			Draw.textC(g, selfie ? "SELFIE" : video ? "VIDEO" : "PHOTO", Phone.W / 2, 15, Theme.YELLOW);
		}

		// The microphone, for a video: with your voice or without. It can be changed while filming.
		if (video) {
			boolean none = noMic();
			boolean off = micOff || none;
			boolean hot = over(mx, my, MIC_X - 10, MIC_Y - 10, 20, 20);
			Draw.circle(g, MIC_X, MIC_Y, 8, off ? (hot ? 0xFFD8DCE4 : Theme.WHITE) : hot ? 0xC0303644 : 0xA0101216);
			Icons.drawC(g, "mic", MIC_X, MIC_Y, off ? 0xFF14161B : Theme.WHITE);
			if (off) {
				// Struck through: no voice goes into the video.
				for (int i = -5; i <= 5; i++) g.fill(MIC_X + i, MIC_Y + i, 2, 1, Theme.RED);
			} else if (rec) {
				// How loud the microphone hears you: a ring that grows with your voice.
				int bars = Math.round(level * 5);
				for (int i = 0; i < bars; i++) g.fill(MIC_X - 12, MIC_Y + 6 - i * 3, 2, 2, Theme.GREEN);
			}
			hit(MIC_X - 11, MIC_Y - 11, 22, 22, () -> {
				phone.click();
				toggleMute();
			});
			String says = none ? "No microphone" : micOff ? "Muted" : rec ? null : phone.admin() ? "Up to 1:00, with sound" : "With sound";
			if (says != null && (!rec || none || micOff)) Draw.textR(g, says, Phone.W - 6, 31, off ? 0xFFFFC8C0 : 0xFFD0D4DC);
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
