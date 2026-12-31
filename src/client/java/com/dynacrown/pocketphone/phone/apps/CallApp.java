package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Calls;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * The screen of a call: who is ringing, who we are ringing, and the call itself. In a video
 * call the other player's picture fills the screen and our own sits small in a corner.
 * The phone shows it by itself for as long as {@link Calls#showing()}.
 */
public final class CallApp extends App {
	/** Where the round buttons sit; public so the checks can tap them. */
	public static final int BUTTON_Y = 176, LEFT_X = 34, RIGHT_X = 92, MID_X = Phone.W / 2;
	public static final int BAR_Y = 199, MUTE_X = 21, CAM_X = 49, FLIP_X = 77, END_X = 105;
	/** The button that shows a video call as large as the window, and small again. */
	public static final int FILL_X = Phone.W - 15, FILL_Y = 84;
	private static final int FACE_Y = 76;

	@Override
	public String title() {
		return "Call";
	}

	@Override
	public String usageName() {
		return "Phone";
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	@Override
	public boolean key(Key k) {
		Calls c = phone.calls;
		// Y, U and M are the keys that do the same with the phone in the pocket.
		if ((k == Key.ENTER || k == Key.Y) && c.state() == Calls.State.RINGING) {
			phone.click();
			c.accept();
			return true;
		}
		if (k == Key.U && c.state() != Calls.State.OVER) {
			phone.click();
			c.hangUp();
			return true;
		}
		if (k == Key.M && c.state() == Calls.State.ACTIVE) {
			phone.click();
			c.toggleMute();
			return true;
		}
		return false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Calls c = phone.calls;
		if (c.state() == Calls.State.ACTIVE && c.video()) video(g, mx, my, c);
		else card(g, mx, my, c);
	}

	private void face(Gfx g, Calls c, int cy, boolean big) {
		int[] face = phone.cloud.face(c.peer());
		int size = big ? 48 : 32;
		if (face != null) {
			Draw.round(g, Phone.W / 2 - size / 2 - 2, cy - size / 2 - 2, size + 4, size + 4, 4, 0x50FFFFFF);
			Ui.face(g, face, Phone.W / 2 - size / 2, cy - size / 2, size);
		} else {
			Ui.avatar(g, c.peerName(), Phone.W / 2, cy, size / 2 - 2);
		}
	}

	/** Everything but a running video call: a face, a name, a line of text, and the buttons. */
	private void card(Gfx g, int mx, int my, Calls c) {
		g.gradient(0, 0, Phone.W, Phone.H, 0xFF1C2638, 0xFF06080C);
		Calls.State s = c.state();
		boolean ringing = s == Calls.State.RINGING, calling = s == Calls.State.CALLING;
		String kind = c.video() ? "Video call" : "Voice call";
		Draw.textC(g, ringing ? "Incoming " + kind.toLowerCase() : kind, Phone.W / 2, 24, Theme.SUB);

		if (ringing || calling) {
			// Two rings that grow and fade, one after the other.
			double t = phone.animSeconds() * (ringing ? 0.9 : 0.6);
			int tint = (ringing ? Theme.GREEN : accent()) & 0xFFFFFF;
			for (int k = 1; k >= 0; k--) {
				double phase = (t + k * 0.5) % 1;
				int alpha = (int) (60 * (1 - phase));
				if (alpha > 3) Draw.circle(g, Phone.W / 2, FACE_Y, 28 + (int) (phase * 20), alpha << 24 | tint);
			}
		}
		face(g, c, FACE_Y, true);
		Draw.textC(g, Draw.fit(g, c.peerName(), Phone.W - 12), Phone.W / 2, 114, Theme.TEXT);

		switch (s) {
			case RINGING -> {
				Draw.textC(g, "is calling you", Phone.W / 2, 126, Theme.SUB);
				round(g, mx, my, LEFT_X, BUTTON_Y, 14, Theme.RED, "hangup", Theme.WHITE, c::decline);
				round(g, mx, my, RIGHT_X, BUTTON_Y, 14, Theme.GREEN, c.video() ? "video" : "call", Theme.WHITE, c::accept);
				Draw.textC(g, "Decline", LEFT_X, BUTTON_Y + 19, Theme.SUB);
				Draw.textC(g, "Accept", RIGHT_X, BUTTON_Y + 19, Theme.SUB);
			}
			case CALLING -> {
				Draw.textC(g, "Calling" + ".".repeat(1 + (int) (phone.animSeconds() * 2) % 3), Phone.W / 2, 126, Theme.SUB);
				round(g, mx, my, MID_X, BUTTON_Y, 14, Theme.RED, "hangup", Theme.WHITE, c::hangUp);
				Draw.textC(g, "Cancel", MID_X, BUTTON_Y + 19, Theme.SUB);
			}
			case ACTIVE -> {
				Draw.textC(g, Clip.time(c.seconds() * 1000L), Phone.W / 2, 126, Theme.GREEN);
				if (c.peerMuted()) Draw.textC(g, "Their mic is off", Phone.W / 2, 138, Theme.DIM);
				else bars(g, Phone.W / 2 - 13, 146, c.voice().peerLevel(), Theme.GREEN);
				boolean m = c.muted();
				if (!c.voice().hasMic()) Draw.textC(g, "No microphone found", Phone.W / 2, 154, Theme.DIM);
				else if (!m) speaking(g, LEFT_X, BUTTON_Y, 14, c.voice().myLevel());
				round(g, mx, my, LEFT_X, BUTTON_Y, 14, m ? Theme.WHITE : Theme.CARD_HI, "mic", m ? 0xFF14161B : Theme.WHITE, c::toggleMute);
				round(g, mx, my, RIGHT_X, BUTTON_Y, 14, Theme.RED, "hangup", Theme.WHITE, c::hangUp);
				Draw.textC(g, m ? "Muted" : "Mute", LEFT_X, BUTTON_Y + 19, Theme.SUB);
				Draw.textC(g, "End", RIGHT_X, BUTTON_Y + 19, Theme.SUB);
			}
			default -> {
				Draw.textC(g, c.note(), Phone.W / 2, 126, c.note().equals("Missed call") ? Theme.RED : Theme.SUB);
				if (c.seconds() > 0) Draw.textC(g, Clip.time(c.seconds() * 1000L), Phone.W / 2, 138, Theme.DIM);
			}
		}
	}

	private void video(Gfx g, int mx, int my, Calls c) {
		g.fill(0, 0, Phone.W, Phone.H, 0xFF000000);
		int[] theirs = c.peerView();
		if (theirs != null && c.peerCam()) {
			g.image(theirs, c.peerW(), c.peerH(), 0, 0, Phone.W, Phone.H);
		} else {
			g.gradient(0, 0, Phone.W, Phone.H, 0xFF1C2638, 0xFF06080C);
			face(g, c, 92, true);
			Draw.textC(g, c.peerCam() ? "Connecting.." : "Camera off", Phone.W / 2, 126, Theme.SUB);
		}
		// Name and time, readable over any picture.
		g.gradient(0, 0, Phone.W, 40, 0xC0000000, 0x00000000);
		String name = Draw.fit(g, c.peerName(), Phone.W - 56), time = Clip.time(c.seconds() * 1000L);
		if (c.peerMuted()) time += "  mic off";
		Draw.round(g, 4, 13, Math.max(g.textWidth(name), g.textWidth(time)) + 7, 23, 4, 0x90000000);
		g.text(name, 7, 16, Theme.WHITE);
		g.text(time, 7, 26, Theme.GREEN);
		if (!c.peerMuted() && c.voice().peerLevel() > 0.02f) bars(g, 7, 46, c.voice().peerLevel(), Theme.GREEN);

		// Our own picture, small, in the corner.
		int sw = 32, sh = 57, sx = Phone.W - sw - 6, sy = 14;
		Draw.round(g, sx - 1, sy - 1, sw + 2, sh + 2, 2, 0xE0FFFFFF);
		int[] mine = c.myView();
		if (mine != null && c.camOn()) {
			g.image(mine, Calls.W, Calls.H, sx, sy, sw, sh);
		} else {
			g.fill(sx, sy, sw, sh, 0xFF14161B);
			Icons.drawC(g, "person", sx + sw / 2, sy + sh / 2, Theme.DIM);
		}

		// Large and small: the same as the key, for the mouse.
		int ex = FILL_X, ey = FILL_Y, er = 7;
		boolean hot = over(mx, my, ex - er, ey - er, 2 * er + 1, 2 * er + 1);
		Draw.circle(g, ex, ey, er, hot ? 0xE0444C5E : 0xC0303644);
		int in = phone.filling() ? 1 : 3;
		for (int sx2 = -1; sx2 <= 1; sx2 += 2) {
			for (int sy2 = -1; sy2 <= 1; sy2 += 2) {
				// Four corners: far apart to say "larger", close together to say "smaller".
				int cx = ex + sx2 * in, cy = ey + sy2 * in;
				g.fill(Math.min(cx, cx + sx2 * (phone.filling() ? 2 : -2)), cy, 3, 1, Theme.WHITE);
				g.fill(cx, Math.min(cy, cy + sy2 * (phone.filling() ? 2 : -2)), 1, 3, Theme.WHITE);
			}
		}
		hit(ex - er - 2, ey - er - 2, 2 * er + 5, 2 * er + 5, () -> {
			phone.click();
			phone.toggleFill();
		});

		g.gradient(0, 170, Phone.W, Phone.H - 170, 0x00000000, 0xD0000000);
		boolean m = c.muted(), cam = c.camOn();
		if (!m && c.voice().hasMic()) speaking(g, MUTE_X, BAR_Y, 11, c.voice().myLevel());
		round(g, mx, my, MUTE_X, BAR_Y, 11, m ? Theme.WHITE : 0xC0303644, "mic", m ? 0xFF14161B : Theme.WHITE, c::toggleMute);
		round(g, mx, my, CAM_X, BAR_Y, 11, cam ? 0xC0303644 : Theme.WHITE, "video", cam ? Theme.WHITE : 0xFF14161B, c::toggleCam);
		round(g, mx, my, FLIP_X, BAR_Y, 11, 0xC0303644, "flip", Theme.WHITE, c::flip);
		round(g, mx, my, END_X, BAR_Y, 11, Theme.RED, "hangup", Theme.WHITE, c::hangUp);
	}

	private void round(Gfx g, int mx, int my, int cx, int cy, int r, int bg, String icon, int fg, Runnable action) {
		boolean hot = over(mx, my, cx - r, cy - r, 2 * r + 1, 2 * r + 1);
		Draw.circle(g, cx, cy, r, hot ? Draw.lighten(bg, 0.14f) : bg);
		Icons.drawC(g, icon, cx, cy, fg);
		hit(cx - r - 2, cy - r - 2, 2 * r + 5, 2 * r + 5, () -> {
			phone.click();
			action.run();
		});
	}

	/** Seven bars that rise with a voice: how loud the other side is. Their feet stand on {@code y}. */
	private void bars(Gfx g, int x, int y, float level, int color) {
		double t = phone.animSeconds();
		for (int i = 0; i < 7; i++) {
			// Each bar sways at its own pace, so the row looks like sound, not like a gauge.
			double sway = 0.55 + 0.45 * Math.sin(t * (9 + i * 2.3) + i * 1.7);
			int h = 1 + (int) Math.round(level * sway * 9);
			g.fill(x + i * 4, y - h, 2, h, level > 0.02f ? color : Theme.DIM);
		}
	}

	/** A ring round the microphone button that swells while we speak. */
	private void speaking(Gfx g, int cx, int cy, int r, float level) {
		if (level < 0.03f) return;
		Draw.circle(g, cx, cy, r + 1 + Math.round(level * 4), 0x6046C46A);
	}
}
