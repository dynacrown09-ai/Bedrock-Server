package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Calls;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Live;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * Somebody else's stream: the picture fills the display, with their name, how many watch, what
 * people write, a line to write yourself and a heart to send. Leaving the screen, or putting the
 * phone away, leaves the stream.
 */
public final class WatchApp extends App {
	private static final int INPUT_Y = Phone.H - Phone.NAV_H - 19;
	/** The heart and the send button: public for the checks. */
	public static final int HEART_X = Phone.W - 13, SEND_X = Phone.W - 34, BUTTON_Y = INPUT_Y + 8;
	private final String id;
	private final TextField input = new TextField(Protocol.LIVE_TEXT, false);
	private boolean gone;
	private long beat = -100;

	public WatchApp() {
		this(null);
	}

	public WatchApp(String id) {
		this.id = id;
		input.placeholder = "Say something";
	}

	@Override
	public String title() {
		return "Stream";
	}

	@Override
	public String usageName() {
		return StreamApp.NAME;
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	@Override
	public void closed() {
		phone.live.leave();
	}

	public void submit() {
		String text = input.text().trim();
		if (text.isEmpty()) return;
		phone.live.say(text);
		input.clear();
	}

	public void heart() {
		phone.live.heart();
		beat = phone.ticks;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Live l = phone.live;
		String want = id != null ? id : l.watching();
		// The phone was put away and taken out again: back into the stream, if it still runs.
		if (!gone && l.watching().isEmpty()) {
			if (id != null && l.note().isEmpty() && l.find(id) != null && !l.live()) l.watch(id);
			else gone = true;
		}
		g.fill(0, 0, Phone.W, Phone.H, 0xFF000000);
		if (gone || want.isEmpty()) {
			g.gradient(0, 0, Phone.W, Phone.H, 0xFF1C2638, 0xFF06080C);
			overlayBar(g, mx, my);
			Icons.drawC(g, "stream", Phone.W / 2, 92, Theme.DIM);
			for (String line : Draw.wrap(g, l.note().isEmpty() ? "The stream has ended" : l.note(), Phone.W - 20)) {
				Draw.textC(g, line, Phone.W / 2, 108, Theme.SUB);
			}
			button(g, mx, my, 28, 126, Phone.W - 56, 17, "Back", Theme.CARD_HI, Theme.WHITE, phone::pop);
			return;
		}
		int[] px = l.view();
		if (px != null) {
			g.image(px, Calls.W, Calls.H, 0, 0, Phone.W, Phone.H);
		} else {
			g.gradient(0, 0, Phone.W, Phone.H, 0xFF1C2638, 0xFF06080C);
			Ui.avatar(g, phone, want, l.watchName(), Phone.W / 2, 92, 16);
			Draw.textC(g, "Connecting..", Phone.W / 2, 118, Theme.SUB);
		}
		overlayBar(g, mx, my);
		String name = Draw.fit(g, l.watchName(), Phone.W - 86);
		g.text(name, 24, Phone.STATUS_H + 5, Theme.WHITE);
		StreamApp.livePill(g, 27 + g.textWidth(name), Phone.STATUS_H + 4);
		Draw.round(g, Phone.W - 30, Phone.STATUS_H + 3, 26, 11, 4, 0x90000000);
		Icons.draw(g, "eye", Phone.W - 27, Phone.STATUS_H + 6, Theme.WHITE);
		Draw.textR(g, String.valueOf(l.viewers()), Phone.W - 7, Phone.STATUS_H + 5, Theme.WHITE);
		if (!l.watchTitle().isEmpty()) {
			String t = Draw.fit(g, l.watchTitle(), Phone.W - 46);
			Draw.round(g, 4, Phone.TOP + 2, g.textWidth(t) + 7, 11, 4, 0x90000000);
			g.text(t, 7, Phone.TOP + 4, Theme.WHITE);
		}
		if (l.theirLevel() > 0.02f) {
			for (int i = 0; i < 5; i++) {
				double sway = 0.55 + 0.45 * Math.sin(phone.animSeconds() * (9 + i * 2.3) + i * 1.7);
				int h = 1 + (int) Math.round(l.theirLevel() * sway * 8);
				g.fill(7 + i * 4, Phone.TOP + 26 - h, 2, h, Theme.GREEN);
			}
		}
		g.gradient(0, 120, Phone.W, Phone.H - 120, 0x00000000, 0xD0000000);
		LiveApp.lines(g, l.said(), INPUT_Y - 3, 6);
		if (l.hearts() > 0) {
			Draw.textR(g, String.valueOf(l.hearts()), Phone.W - 6, INPUT_Y - 12, Theme.WHITE);
		}

		Draw.round(g, 4, INPUT_Y, Phone.W - 50, 15, 7, 0xB0101319);
		input.render(g, 10, INPUT_Y + 4, Phone.W - 62, phone.focused(input), phone.ticks, Theme.WHITE);
		hit(4, INPUT_Y, Phone.W - 50, 15, () -> phone.focus(input));
		boolean ready = !input.text().trim().isEmpty();
		Draw.circle(g, SEND_X, BUTTON_Y, 8, ready ? accent() : 0xB0101319);
		Icons.drawC(g, "send", SEND_X, BUTTON_Y, ready ? Theme.WHITE : Theme.DIM);
		hit(SEND_X - 10, INPUT_Y - 2, 20, 19, () -> {
			phone.click();
			submit();
		});
		// The heart jumps when it is sent.
		long since = phone.ticks - beat;
		int r = since < 6 ? 10 : 8;
		Draw.circle(g, HEART_X, BUTTON_Y, r, since < 6 ? Theme.RED : 0xB0101319);
		Icons.drawC(g, "heart", HEART_X, BUTTON_Y + 1, since < 6 ? Theme.WHITE : Theme.RED);
		hit(HEART_X - 10, INPUT_Y - 2, 21, 19, () -> {
			phone.click();
			heart();
		});
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER) {
			submit();
			return true;
		}
		return false;
	}
}
