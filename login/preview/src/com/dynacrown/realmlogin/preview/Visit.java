package com.dynacrown.realmlogin.preview;

import java.util.UUID;
import java.util.concurrent.ExecutorService;

import com.dynacrown.realmlogin.core.Accounts;
import com.dynacrown.realmlogin.core.Gate;
import com.dynacrown.realmlogin.core.Settings;
import com.dynacrown.realmlogin.core.Wire;
import com.dynacrown.realmlogin.ui.LoginForm;
import com.dynacrown.realmlogin.ui.Surface;

/**
 * One visitor of the preview: a player, a server of their own, and the screen between them. The
 * server's side is the mod's real gate with a real (unwritten) list of passwords; only the game
 * around them is missing.
 */
final class Visit {
	enum Where {
		/** Before the gate: the sign-in screen shows. */
		GATE,
		/** Signed in: in the game the screen is gone and the player plays. */
		IN,
		/** Sent away, or left: in the game the "Disconnected" screen shows. */
		OUT
	}

	private final ExecutorService work;
	private final Settings settings = new Settings();
	private Accounts accounts = new Accounts();
	private Gate gate = new Gate(accounts, settings);
	private final UUID id = UUID.randomUUID();
	final String name;

	private LoginForm form;
	private Where where = Where.OUT;
	private String reason = "";
	private boolean registeredNow;
	long used = System.currentTimeMillis();

	Visit(String name, ExecutorService work) {
		this.name = name;
		this.work = work;
		join();
	}

	synchronized Where where() {
		return where;
	}

	synchronized boolean known() {
		return accounts.has(id);
	}

	synchronized String reason() {
		return reason;
	}

	synchronized LoginForm form() {
		return form;
	}

	/** The player comes to the server: held at the gate, and told what is needed. */
	synchronized void join() {
		long now = System.currentTimeMillis();
		gate.leave(id);
		gate.hold(id);
		Gate.Need need = gate.enter(id, name, now);
		form = new LoginForm(this::fromScreen);
		form.receive(Wire.join(Wire.NEED, need.register() ? Wire.REGISTER : Wire.LOGIN, settings.serverName, name, need.secondsLeft(), need.triesLeft(), settings.minLength, settings.maxLength), now);
		where = Where.GATE;
		reason = "";
	}

	/** The server forgets this player: the next time they come they are new. */
	synchronized void forget() {
		accounts = new Accounts();
		gate = new Gate(accounts, settings);
		join();
	}

	/** What the screen sends, as the server takes it. The password is stirred away from this thread, as in the game. */
	private void fromScreen(String text) {
		String[] p = Wire.split(text);
		if (Wire.QUIT.equals(p[0])) {
			synchronized (this) {
				gate.leave(id);
				where = Where.OUT;
				reason = "You left the realm. See you soon!";
			}
			return;
		}
		boolean register = Wire.REGISTER.equals(p[0]);
		if (!register && !Wire.LOGIN.equals(p[0])) return;
		String password = p.length > 1 ? p[1] : "";
		Gate g;
		synchronized (this) {
			g = gate;
		}
		work.execute(() -> {
			Gate.Outcome o = g.submit(id, register, password, System.currentTimeMillis());
			synchronized (this) {
				if (g != gate) return;
				long now = System.currentTimeMillis();
				switch (o.kind()) {
					case REGISTERED, SIGNED_IN -> {
						form.receive(Wire.join(Wire.OK, register ? Wire.REGISTER : Wire.LOGIN), now);
						registeredNow = o.kind() == Gate.Kind.REGISTERED;
						where = Where.IN;
					}
					case ERROR -> form.receive(Wire.join(Wire.ERROR, o.text(), o.triesLeft()), now);
					case KICK -> {
						g.leave(id);
						where = Where.OUT;
						reason = o.text();
					}
					case NONE -> {
					}
				}
			}
		});
	}

	/** Once a second: whoever took too long is sent away. */
	synchronized void second() {
		if (where == Where.GATE && gate.late(System.currentTimeMillis()).contains(id)) {
			gate.leave(id);
			where = Where.OUT;
			reason = "You took too long to sign in.";
		}
	}

	private static void centred(Surface s, String text, int w, int y, int argb) {
		s.text(text, (w - s.textWidth(text)) / 2, y, argb);
	}

	/** Draws what the player sees just now on a screen of w by h. */
	synchronized void render(Surface s, int w, int h, int mx, int my) {
		long now = System.currentTimeMillis();
		if (where == Where.GATE) {
			form.render(s, w, h, mx, my, now);
			return;
		}
		s.art(w, h);
		if (where == Where.IN) {
			// In the game the screen is simply gone and the world is there. Here a note says so.
			s.fill(0, 0, w, h, 0x30000000);
			int cw = Math.min(w - 16, 250), cx = (w - cw) / 2, cy = h / 2 - 34;
			s.fill(cx, cy, cw, 68, 0xD2101320);
			s.fill(cx, cy, cw, 2, 0xFF58C76A);
			centred(s, registeredNow ? "Your password is kept. You are in!" : "Signed in. Welcome back!", w, cy + 12, 0xFF7CE38B);
			centred(s, "In the game the sign-in screen is gone", w, cy + 30, 0xFFD2D2DC);
			centred(s, "now, and " + name + " can move and play.", w, cy + 40, 0xFFD2D2DC);
			centred(s, "(this note is only in the preview)", w, cy + 54, 0xFF9A9AAC);
		} else {
			// The game's own "Disconnected" screen, more or less.
			s.fill(0, 0, w, h, 0xC0100C08);
			centred(s, "Connection Lost", w, h / 2 - 30, 0xFFAAAAAA);
			centred(s, reason, w, h / 2 - 10, 0xFFFFFFFF);
			int bw = 160, bx = (w - bw) / 2, by = h / 2 + 14;
			s.fill(bx, by, bw, 20, 0xFF000000);
			s.fill(bx + 1, by + 1, bw - 2, 18, 0xFF6F6F6F);
			centred(s, "Back to Server List", w, by + 6, 0xFFFFFFFF);
		}
	}

	synchronized void click(int x, int y) {
		if (where == Where.GATE) form.click(x, y);
	}

	synchronized void key(LoginForm.Key k) {
		if (where == Where.GATE) form.key(k);
	}

	synchronized void typed(String text) {
		if (where == Where.GATE) form.typed(text);
	}
}
