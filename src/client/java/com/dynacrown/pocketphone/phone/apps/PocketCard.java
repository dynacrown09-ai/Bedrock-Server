package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Calls;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * What shows in the corner of the game while the phone is in the pocket and something goes on in
 * it: a call that rings, with the keys that answer and decline it; a call that is on, with who it
 * is, how long it has run and the keys that mute and end it (a video call with the other side's
 * picture, and the key that brings it up large); a voice recording, with its time and the key
 * that stops it. The player walks, digs and builds meanwhile.
 */
public final class PocketCard {
	/** How wide the card of a call without a picture, and of a recording, is. */
	public static final int W = 118;

	private PocketCard() {
	}

	/** Draws from 0,0. Nothing when the pocket has nothing to show. */
	public static void render(Phone phone, Gfx g) {
		Calls c = phone.calls;
		if (phone.callInPocket()) video(phone, g, c);
		else if (c.showing()) call(phone, g, c);
		else if (phone.recorder.recording()) recording(phone, g);
	}

	/** A key as it looks on a keyboard, and what it does. Returns how wide that came out. */
	private static int key(Gfx g, int x, int y, String key, String does, int color) {
		int kw = g.textWidth(key) + 6;
		Draw.round(g, x, y, kw, 10, 2, color);
		g.text(key, x + 3, y + 1, 0xFF101319);
		g.text(does, x + kw + 3, y + 1, Theme.TEXT);
		return kw + 3 + g.textWidth(does);
	}

	private static void keyRight(Gfx g, int right, int y, String key, String does, int color) {
		key(g, right - (g.textWidth(key) + 9 + g.textWidth(does)), y, key, does, color);
	}

	private static void video(Phone phone, Gfx g, Calls c) {
		int w = Phone.POCKET_W, h = Phone.POCKET_H;
		Draw.round(g, -2, -2, w + 4, h + 4, 4, 0xE0101319);
		g.pushClip(0, 0, w, h);
		int[] theirs = c.peerCam() ? c.peerView() : null;
		if (theirs != null) {
			g.image(theirs, c.peerW(), c.peerH(), 0, 0, w, h);
		} else {
			g.gradient(0, 0, w, h, 0xFF1C2638, 0xFF06080C);
			Icons.drawC(g, "person", w / 2, h / 2 - 8, Theme.DIM);
			Draw.textC(g, c.peerCam() ? "Connecting.." : "Camera off", w / 2, h / 2 + 4, Theme.SUB);
		}
		g.gradient(0, 0, w, 26, 0xD0000000, 0x00000000);
		g.text(Draw.fit(g, c.peerName(), w - 6), 3, 3, Theme.WHITE);
		String time = Clip.time(c.seconds() * 1000L);
		if (c.muted()) time += "  muted";
		g.text(Draw.fit(g, time, w - 6), 3, 13, c.muted() ? Theme.SUB : Theme.GREEN);
		g.gradient(0, h - 48, w, 48, 0x00000000, 0xF0000000);
		Draw.textC(g, "Press " + phone.host.keyName(Key.S) + " for", w / 2, h - 33, Theme.WHITE);
		Draw.textC(g, "full screen", w / 2, h - 23, Theme.WHITE);
		Draw.textC(g, phone.host.keyName(Key.M) + ": mute  " + phone.host.keyName(Key.U) + ": end", w / 2, h - 11, Theme.SUB);
		g.popClip();
	}

	private static void call(Phone phone, Gfx g, Calls c) {
		Calls.State s = c.state();
		boolean keys = s == Calls.State.RINGING || s == Calls.State.CALLING || s == Calls.State.ACTIVE;
		int w = W, h = keys ? 44 : 30;
		Draw.round(g, -2, -2, w + 4, h + 4, 4, 0xE8101319);
		if (s == Calls.State.RINGING) {
			// A green edge that breathes: something wants an answer.
			double beat = 0.5 + 0.5 * Math.sin(phone.animSeconds() * Math.PI * 2 * 1.5);
			Draw.roundOutline(g, -2, -2, w + 4, h + 4, 4, Draw.alpha(Theme.GREEN, 110 + (int) (145 * beat)));
		}
		Ui.avatar(g, phone, c.peer(), c.peerName(), 14, 14, 9);
		g.text(Draw.fit(g, c.peerName(), w - 34), 28, 4, Theme.WHITE);
		String line;
		int color = Theme.SUB;
		switch (s) {
			case RINGING -> {
				line = c.video() ? "Video call" : "is calling you";
				color = Theme.GREEN;
			}
			case CALLING -> line = "Calling" + ".".repeat(1 + (int) (phone.animSeconds() * 2) % 3);
			case ACTIVE -> {
				line = Clip.time(c.seconds() * 1000L) + (c.muted() ? "  you are muted" : c.peerMuted() ? "  their mic is off" : "");
				color = c.muted() ? Theme.SUB : Theme.GREEN;
			}
			default -> {
				line = c.note();
				if (line.equals("Missed call")) color = Theme.RED;
			}
		}
		g.text(Draw.fit(g, line, w - 34), 28, 15, color);
		if (s == Calls.State.ACTIVE && !c.peerMuted()) {
			// How loud the other side is: a voice can be seen as well as heard.
			int level = Math.max(0, Math.min(18, Math.round(c.voice().peerLevel() * 18)));
			g.fill(w - 5, 4, 2, 18, 0x40FFFFFF);
			if (level > 0) g.fill(w - 5, 22 - level, 2, level, Theme.GREEN);
		}
		int y = 31;
		switch (s) {
			case RINGING -> {
				key(g, 4, y, phone.host.keyName(Key.Y), "answer", Theme.GREEN);
				keyRight(g, w - 4, y, phone.host.keyName(Key.U), "decline", Theme.RED);
			}
			case CALLING -> key(g, 4, y, phone.host.keyName(Key.U), "cancel", Theme.RED);
			case ACTIVE -> {
				key(g, 4, y, phone.host.keyName(Key.M), c.muted() ? "unmute" : "mute", Theme.WHITE);
				keyRight(g, w - 4, y, phone.host.keyName(Key.U), "end", Theme.RED);
			}
			default -> {
			}
		}
	}

	private static void recording(Phone phone, Gfx g) {
		int w = W, h = 34;
		Draw.round(g, -2, -2, w + 4, h + 4, 4, 0xE8101319);
		// The red light of a recorder: on, and dimmer, once a second.
		boolean lit = phone.animSeconds() % 1.0 < 0.6;
		Draw.circle(g, 9, 8, 4, lit ? Theme.RED : Draw.alpha(Theme.RED, 90));
		g.text("Recording", 18, 4, Theme.WHITE);
		String time = Clip.time(phone.recorder.recordedMs());
		g.text(time, w - 5 - g.textWidth(time), 4, Theme.TEXT);
		// How loud the microphone hears: whether a voice gets in at all.
		int level = Math.max(0, Math.min(w - 10, Math.round(phone.recorder.level() * (w - 10))));
		g.fill(5, 16, w - 10, 2, 0x40FFFFFF);
		if (level > 0) g.fill(5, 16, level, 2, Theme.RED);
		key(g, 4, 21, phone.host.keyName(Key.J), "stop and keep", Theme.WHITE);
	}
}
