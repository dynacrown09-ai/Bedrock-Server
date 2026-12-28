package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Assistant;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * ChatGPT: where the ChatGPT server is and the access code for it. The OpenAI key is not asked
 * for here, and must never be: it belongs to the server.
 */
public final class GptSetupApp extends App {
	private final Scroller scroll = new Scroller();
	private final TextField address = new TextField(Assistant.MAX_URL, false);
	private final TextField code = new TextField(Assistant.MAX_CODE, false);
	/** True from pressing Connect until the server has answered, so the outcome is shown once. */
	private boolean trying;

	public GptSetupApp() {
		address.placeholder = "http://localhost:8000";
		code.placeholder = "from the server's owner";
	}

	@Override
	public String title() {
		return "Server";
	}

	@Override
	public String usageName() {
		return Assistant.APP_NAME;
	}

	@Override
	public void opened() {
		address.set(phone.assistant.url());
		code.set(phone.assistant.code());
		phone.focus(address.isEmpty() ? address : code.isEmpty() ? code : null);
	}

	public TextField address() {
		return address;
	}

	public TextField code() {
		return code;
	}

	/** Saves what was typed and asks the server whether it lets us in. */
	public void connect() {
		Assistant ai = phone.assistant;
		String url = Assistant.tidyUrl(address.text());
		address.set(url);
		String problem = Assistant.urlProblem(url);
		if (problem == null && code.text().isBlank()) problem = "Enter the access code";
		if (problem != null) {
			phone.sound(com.dynacrown.pocketphone.phone.Host.Sound.ERROR);
			phone.toast(problem);
			return;
		}
		ai.configure(url, code.text());
		phone.save();
		trying = true;
		ai.connect();
	}

	@Override
	public void tick() {
		Assistant ai = phone.assistant;
		if (trying && ai.link() == Assistant.Link.OK) {
			trying = false;
			phone.pop();
		} else if (trying && ai.link() == Assistant.Link.FAILED) {
			trying = false;
			phone.sound(com.dynacrown.pocketphone.phone.Host.Sound.ERROR);
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Assistant ai = phone.assistant;
		int top = Phone.TOP;
		int h = Phone.BOTTOM - top;
		scroll.view(top, h);
		clip(g, 0, top, Phone.W, h);
		int y = top + 6 - scroll.off;
		int start = y;

		y = field(g, y, "SERVER ADDRESS", address);
		y = field(g, y, "ACCESS CODE", code);
		y += 2;

		boolean checking = ai.link() == Assistant.Link.CHECKING;
		if (checking) {
			Draw.round(g, 6, y, Phone.W - 12, 18, 5, Theme.CARD_HI);
			Draw.textC(g, "Connecting..", Phone.W / 2, y + 5, Theme.SUB);
		} else {
			button(g, mx, my, 6, y, Phone.W - 12, 18, "Connect", GptApp.GREEN, Theme.WHITE, this::connect);
		}
		y += 24;

		// What the server said last.
		if (ai.link() == Assistant.Link.OK) {
			Draw.round(g, 5, y, Phone.W - 10, ai.serverReady() ? 30 : 20, 6, Theme.CARD);
			g.text("Connected", 11, y + 6, Theme.GREEN);
			if (ai.serverReady()) {
				g.text("Model", 11, y + 17, Theme.SUB);
				Draw.textR(g, Draw.fit(g, ai.model(), 70), Phone.W - 11, y + 17, Theme.TEXT);
				y += 36;
			} else {
				y += 24;
				for (String l : Draw.wrap(g, ai.serverProblem(), Phone.W - 20)) {
					g.text(l, 10, y, Theme.YELLOW);
					y += 10;
				}
				y += 6;
			}
		} else if (ai.link() == Assistant.Link.FAILED && ai.linkError() != null) {
			for (String l : Draw.wrap(g, ai.linkError(), Phone.W - 20)) {
				g.text(l, 10, y, 0xFFFFB4B8);
				y += 10;
			}
			y += 6;
		}

		for (String l : Draw.wrap(g, "Whoever runs the ChatGPT server gives you both. The OpenAI key stays on that server: never type it here.", Phone.W - 20)) {
			g.text(l, 10, y, Theme.DIM);
			y += 10;
		}

		unclip(g);
		scroll.content(y - start + 10);
		scroll.bar(g, Phone.W);
	}

	private int field(Gfx g, int y, String label, TextField f) {
		g.text(label, 8, y, Theme.DIM);
		y += 11;
		boolean on = phone.focused(f);
		Draw.round(g, 5, y, Phone.W - 10, 17, 5, Theme.CARD);
		if (on) Draw.roundOutline(g, 5, y, Phone.W - 10, 17, 5, GptApp.GREEN);
		f.render(g, 10, y + 5, Phone.W - 20, on, phone.ticks, Theme.TEXT);
		hit(5, y, Phone.W - 10, 17, () -> phone.focus(f));
		return y + 23;
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER || k == Key.TAB || k == Key.DOWN || k == Key.UP) {
			if (phone.focused(address)) {
				phone.focus(code);
			} else if (phone.focused(code) && k == Key.ENTER) {
				connect();
			} else {
				phone.focus(address);
			}
			return true;
		}
		return false;
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		scroll.drag(dy);
	}
}
