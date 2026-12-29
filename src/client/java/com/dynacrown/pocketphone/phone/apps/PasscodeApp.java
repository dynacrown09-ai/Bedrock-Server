package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.Theme;

/** Settings: set the passcode, change it, or turn it off. Changing and turning off ask for the old one first. */
public final class PasscodeApp extends PadApp {
	public enum Mode { SET, CHANGE, OFF }

	private enum Step { CURRENT, NEW, REPEAT }

	private final Mode mode;
	private Step step;
	private String typed = "", first = "", note = "";

	public PasscodeApp(Mode mode) {
		this.mode = mode;
		this.step = mode == Mode.SET ? Step.NEW : Step.CURRENT;
	}

	@Override
	public String title() {
		return "Passcode";
	}

	@Override
	public String usageName() {
		return "Settings";
	}

	public void digit(int d) {
		if (d < 0 || d > 9 || typed.length() >= Store.CODE_LEN) return;
		phone.click();
		typed += d;
		note = "";
		if (typed.length() < Store.CODE_LEN) return;
		String code = typed;
		typed = "";
		switch (step) {
			case CURRENT -> {
				if (!phone.store.checkPasscode(code)) {
					note = "Wrong passcode";
					phone.sound(Host.Sound.ERROR);
				} else if (mode == Mode.OFF) {
					phone.store.clearPasscode();
					phone.save();
					phone.toast("Passcode off");
					phone.pop();
				} else {
					step = Step.NEW;
				}
			}
			case NEW -> {
				first = code;
				step = Step.REPEAT;
			}
			case REPEAT -> {
				if (!code.equals(first)) {
					note = "They did not match";
					phone.sound(Host.Sound.ERROR);
					step = Step.NEW;
				} else {
					phone.store.setPasscode(code);
					phone.save();
					phone.toast("Passcode set");
					phone.pop();
				}
			}
		}
	}

	public void erase() {
		if (!typed.isEmpty()) typed = typed.substring(0, typed.length() - 1);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int y = Phone.TOP + 8;
		String ask = switch (step) {
			case CURRENT -> "Enter your passcode";
			case NEW -> mode == Mode.CHANGE ? "Choose a new passcode" : "Choose a passcode";
			case REPEAT -> "Enter it once more";
		};
		Draw.textC(g, ask, Phone.W / 2, y, Theme.TEXT);
		dots(g, y + 20, typed.length(), accent());
		if (!note.isEmpty()) Draw.textC(g, note, Phone.W / 2, y + 30, Theme.RED);
		pad(g, mx, my, y + 43, Theme.CARD, this::digit, this::erase);
		int ty = y + 43 + PAD_H + 6;
		String hint = step == Step.CURRENT ? "" : "Asked every time the phone opens. Forget it and there is no way in.";
		for (String l : Draw.wrap(g, hint, Phone.W - 16)) {
			if (ty + 9 > Phone.BOTTOM) break;
			g.text(l, 8, ty, Theme.DIM);
			ty += 9;
		}
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.BACKSPACE) {
			erase();
			return true;
		}
		return false;
	}

	@Override
	public boolean typed(String s) {
		for (int i = 0; i < s.length(); i++) {
			if (Character.isDigit(s.charAt(i))) digit(s.charAt(i) - '0');
		}
		return true;
	}
}
