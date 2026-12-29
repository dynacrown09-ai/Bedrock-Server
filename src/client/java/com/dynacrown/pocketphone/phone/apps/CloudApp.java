package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Cloud;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * The first thing a new phone shows: signing in to Dyna Cloud. The name is the player's own and
 * cannot be changed; the password is made up here the first time and asked for after that.
 * Nothing else on the phone can be reached while this page is up.
 */
public final class CloudApp extends App {
	public static final String NAME = "Dyna Cloud";
	private static final String[] CROWN = {
		"#.....#.....#",
		"#.....#.....#",
		"##...###...##",
		"###.#####.###",
		"#############",
		"#b###r#r###b#",
		"#############",
	};
	private static final int GOLD = 0xFFEDB508, GEM_RED = 0xFFED0808, GEM_BLUE = 0xFF0486FF;

	private final TextField pass = new TextField(Protocol.PASS_MAX, false);
	private final TextField again = new TextField(Protocol.PASS_MAX, false);
	private Cloud.State formFor;

	@Override
	public String title() {
		return NAME;
	}

	@Override
	public String usageName() {
		return NAME;
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	/** A crown, {@code scale} screen pixels for each of its own. */
	public static void crown(Gfx g, int x, int y, int scale) {
		for (int row = 0; row < CROWN.length; row++) {
			String line = CROWN[row];
			for (int col = 0; col < line.length(); col++) {
				char c = line.charAt(col);
				if (c == '.') continue;
				g.fill(x + col * scale, y + row * scale, scale, scale, c == 'r' ? GEM_RED : c == 'b' ? GEM_BLUE : GOLD);
			}
		}
	}

	private boolean creating() {
		return phone.cloud.state() == Cloud.State.NEW;
	}

	private boolean form() {
		Cloud.State s = phone.cloud.state();
		return s == Cloud.State.NEW || s == Cloud.State.RETURNING;
	}

	/** Sends what is typed: makes the account, or signs in. */
	public void submit() {
		Cloud c = phone.cloud;
		if (!form() || c.busy()) return;
		String problem = creating() ? c.signUp(pass.text(), again.text()) : c.signIn(pass.text());
		if (problem != null && problem.isEmpty()) return;
		if (problem != null) phone.sound(Host.Sound.ERROR);
		// Sent, or refused: either way the dots go, since nobody can see what is wrong with them.
		// The password stays nowhere on the phone.
		pass.clear();
		again.clear();
		phone.focus(pass);
	}

	@Override
	public boolean key(Key k) {
		if (!form()) return false;
		if (k == Key.TAB || k == Key.DOWN || k == Key.UP) {
			if (creating()) phone.focus(phone.focused(pass) ? again : pass);
			return true;
		}
		if (k == Key.ENTER) {
			if (creating() && phone.focused(pass) && again.isEmpty()) phone.focus(again);
			else submit();
			return true;
		}
		return false;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Cloud c = phone.cloud;
		g.fill(0, 0, Phone.W, Phone.H, Theme.BG);
		Draw.roundGradient(g, 0, 0, Phone.W, 56, 0, 0xFF1F58D0, 0xFF0B1F5A);
		crown(g, Phone.W / 2 - 13, 17, 2);
		Draw.textC(g, NAME, Phone.W / 2, 38, Theme.WHITE);

		if (formFor != c.state()) {
			formFor = c.state();
			pass.clear();
			again.clear();
		}
		switch (c.state()) {
			case NEW, RETURNING -> form(g, mx, my, c);
			case OFFLINE -> {
				Draw.textC(g, "No signal", Phone.W / 2, 68, Theme.TEXT);
				int y = 84;
				for (String l : Draw.wrap(g, NAME + " needs a server that runs Pocket Phone. Messages, DynaBook and DynaTok wait until then.", Phone.W - 20)) {
					Draw.textC(g, l, Phone.W / 2, y, Theme.SUB);
					y += 10;
				}
				button(g, mx, my, 8, 172, Phone.W - 16, 17, "Go on without it", accent(), Theme.WHITE, c::skip);
			}
			default -> {
				Draw.textC(g, "Connecting..", Phone.W / 2, 100, Theme.TEXT);
				Draw.textC(g, "One moment", Phone.W / 2, 113, Theme.DIM);
			}
		}
	}

	private void form(Gfx g, int mx, int my, Cloud c) {
		boolean creating = creating();
		if (!phone.focused(pass) && !phone.focused(again)) phone.focus(pass);
		Draw.textC(g, creating ? "Set up your phone" : "Welcome back", Phone.W / 2, 63, Theme.TEXT);

		int y = 77;
		g.text("USERNAME", 8, y, Theme.DIM);
		Draw.round(g, 6, y + 9, Phone.W - 12, 15, 5, Theme.CARD);
		g.text(Draw.fit(g, phone.host.playerName(), Phone.W - 36), 11, y + 13, Theme.SUB);
		com.dynacrown.pocketphone.phone.Icons.draw(g, "lock", Phone.W - 20, y + 13, Theme.DIM);
		y += 28;
		y = secret(g, mx, my, y, "PASSWORD", pass);
		if (creating) y = secret(g, mx, my, y, "REPEAT PASSWORD", again);

		int wait = c.waitSeconds();
		String note = wait > 0 ? "Wait " + wait + " s" : c.error();
		if (!note.isEmpty()) {
			List<String> lines = Draw.wrap(g, note, Phone.W - 10);
			for (int i = 0; i < Math.min(2, lines.size()); i++) {
				Draw.textC(g, lines.get(i), Phone.W / 2, y, Theme.RED);
				if (i == 0 && lines.size() > 1) y += 9;
			}
		}
		y += 10;
		boolean can = !c.busy() && wait == 0;
		String label = c.busy() ? "One moment.." : creating ? "Create account" : "Sign in";
		button(g, mx, my, 8, y, Phone.W - 16, 17, label, can ? accent() : Theme.CARD_HI, can ? Theme.WHITE : Theme.DIM, this::submit);
		y += 22;
		List<String> foot = Draw.wrap(g, creating ? "A new password, not your Minecraft one!" : "Forgot it? Ask the server owner.", Phone.W - 14);
		for (String l : foot) {
			Draw.textC(g, l, Phone.W / 2, y, Theme.DIM);
			y += 9;
		}
	}

	/** A field that shows a dot for every character typed. */
	private int secret(Gfx g, int mx, int my, int y, String label, TextField field) {
		boolean on = phone.focused(field);
		g.text(label, 8, y, Theme.DIM);
		Draw.round(g, 6, y + 9, Phone.W - 12, 15, 5, on ? Theme.CARD_HI : Theme.CARD);
		int n = field.text().length(), room = (Phone.W - 26) / 6;
		int shown = Math.min(n, room);
		for (int i = 0; i < shown; i++) Draw.circle(g, 13 + i * 6, y + 16, 1, Theme.TEXT);
		if (on && (phone.ticks / 6) % 2 == 0) g.fill(11 + shown * 6, y + 12, 1, 9, Theme.TEXT);
		hit(6, y + 9, Phone.W - 12, 15, () -> phone.focus(field));
		return y + 28;
	}
}
