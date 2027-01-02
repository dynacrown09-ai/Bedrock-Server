package com.dynacrown.dynalaptop.client;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import com.dynacrown.dynalaptop.ui.Os.Key;
import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * Which key is which, asked of the game itself: the numbers the game gives its keys and buttons
 * are not the same in every version, so none is written down here. Each is looked up by name.
 */
final class McKeys {
	private static final Map<Integer, Key> KEYS = new HashMap<>();
	private static final Method IS_LEFT = method(MouseButtonEvent.class, "isLeftMouse");
	private static final Method IS_ESCAPE = method(KeyEvent.class, "isEscape");
	private static final int LEFT = number("MOUSE_BUTTON_LEFT");

	static {
		put(Key.ESCAPE, "KEY_ESCAPE");
		put(Key.ENTER, "KEY_RETURN", "KEY_ENTER");
		put(Key.BACKSPACE, "KEY_BACKSPACE");
		put(Key.TAB, "KEY_TAB");
		put(Key.LEFT, "KEY_LEFT");
		put(Key.RIGHT, "KEY_RIGHT");
		put(Key.UP, "KEY_UP");
		put(Key.DOWN, "KEY_DOWN");
		put(Key.DELETE, "KEY_DELETE");
		int pad = number("KEY_NUMPADENTER");
		if (pad != Integer.MIN_VALUE) KEYS.putIfAbsent(pad, Key.ENTER);
	}

	private McKeys() {
	}

	private static Method method(Class<?> on, String name) {
		try {
			return on.getMethod(name);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** The game's number for the key or button of that name, or Integer.MIN_VALUE when it has none. */
	static int number(String name) {
		try {
			return InputConstants.class.getField(name).getInt(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Integer.MIN_VALUE;
		}
	}

	private static void put(Key key, String... names) {
		for (String name : names) {
			int n = number(name);
			if (n != Integer.MIN_VALUE) {
				KEYS.putIfAbsent(n, key);
				return;
			}
		}
	}

	/** The screen's name for a key the game reports, or null for a key it has no use for. */
	static Key of(KeyEvent e) {
		if (IS_ESCAPE != null) {
			try {
				if (Boolean.TRUE.equals(IS_ESCAPE.invoke(e))) return Key.ESCAPE;
			} catch (ReflectiveOperationException | RuntimeException ex) {
				// The table knows Escape as well.
			}
		}
		return KEYS.get(e.key());
	}

	private static final int[] LETTERS = {number("KEY_W"), number("KEY_A"), number("KEY_S"), number("KEY_D"), number("KEY_SPACE")};

	/** For a key the games steer with besides the arrows (W, A, S, D and the space bar), what it types; else null. */
	static String letter(KeyEvent e) {
		int key = e.key();
		for (int i = 0; i < LETTERS.length; i++) if (LETTERS[i] != Integer.MIN_VALUE && LETTERS[i] == key) return "wasd ".substring(i, i + 1);
		return null;
	}

	/** Whether this is the button a click is made with. */
	static boolean left(MouseButtonEvent e) {
		if (IS_LEFT != null) {
			try {
				return Boolean.TRUE.equals(IS_LEFT.invoke(e));
			} catch (ReflectiveOperationException | RuntimeException ex) {
				// Counted below.
			}
		}
		return e.button() == (LEFT == Integer.MIN_VALUE ? 0 : LEFT);
	}
}
