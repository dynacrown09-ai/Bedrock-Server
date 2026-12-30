package com.dynacrown.pocketphone.phone.apps;

import java.util.function.Function;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** One line to type a name into, and a button that keeps it. Used wherever something on the phone is renamed. */
public final class NameApp extends App {
	private final String title, app, hint;
	private final TextField field;
	private final Function<String, String> save;
	private String problem = "";

	/**
	 * @param app  the app this screen belongs to, as Screen Time lists it
	 * @param save takes the name; returns null when it was kept, else why it was not
	 */
	public NameApp(String title, String app, String hint, String now, int max, Function<String, String> save) {
		this.title = title;
		this.app = app;
		this.hint = hint;
		this.save = save;
		field = new TextField(max, false);
		field.placeholder = "Name";
		field.set(now);
		field.cursorToEnd();
	}

	@Override
	public String title() {
		return title;
	}

	@Override
	public String usageName() {
		return app;
	}

	@Override
	public void opened() {
		phone.focus(field);
	}

	/** Types a name, for the checks. */
	public void set(String name) {
		field.set(name);
	}

	public void submit() {
		String why = save.apply(field.text().trim());
		if (why == null) {
			phone.pop();
		} else {
			problem = why;
			phone.sound(com.dynacrown.pocketphone.phone.Host.Sound.ERROR);
		}
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int y = Phone.TOP + 12;
		g.text("NAME", 10, y, Theme.DIM);
		Draw.round(g, 8, y + 11, Phone.W - 16, 17, 4, Theme.CARD);
		field.render(g, 13, y + 16, Phone.W - 26, phone.focused(field), phone.ticks, Theme.TEXT);
		hit(8, y + 11, Phone.W - 16, 17, () -> phone.focus(field));
		int ty = y + 34;
		for (String l : Draw.wrap(g, problem.isEmpty() ? hint : problem, Phone.W - 20)) {
			g.text(l, 10, ty, problem.isEmpty() ? Theme.DIM : Theme.RED);
			ty += 10;
		}
		button(g, mx, my, 8, ty + 8, Phone.W - 16, 17, "Save", accent(), Theme.WHITE, this::submit);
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
