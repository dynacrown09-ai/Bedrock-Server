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
	private static final int FACE_Y = 76;
	private int[] small;
	private int[] smallOf;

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
		if (k == Key.ENTER && c.state() == Calls.State.RINGING) {
			phone.click();
			c.accept();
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
				boolean m = c.muted();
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
		int top = (Phone.H - Calls.H * 2) / 2;
		int[] theirs = c.peerView();
		if (theirs != null && c.peerCam()) {
			Draw.image(g, theirs, Calls.W, Calls.H, 0, top, 2);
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

		// Our own picture, half the size, in the corner.
		int sw = Calls.W / 2, sh = Calls.H / 2, sx = Phone.W - sw - 6, sy = 14;
		Draw.round(g, sx - 1, sy - 1, sw + 2, sh + 2, 2, 0xE0FFFFFF);
		int[] mine = c.myView();
		if (mine != null && c.camOn()) {
			if (mine != smallOf) {
				if (small == null) small = new int[sw * sh];
				for (int y = 0; y < sh; y++) {
					for (int x = 0; x < sw; x++) small[y * sw + x] = mine[y * 2 * Calls.W + x * 2];
				}
				smallOf = mine;
			}
			Draw.image(g, small, sw, sh, sx, sy, 1);
		} else {
			g.fill(sx, sy, sw, sh, 0xFF14161B);
			Icons.drawC(g, "person", sx + sw / 2, sy + sh / 2, Theme.DIM);
		}

		g.gradient(0, 170, Phone.W, Phone.H - 170, 0x00000000, 0xD0000000);
		boolean m = c.muted(), cam = c.camOn();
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
}
