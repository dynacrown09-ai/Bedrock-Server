package com.dynacrown.pocketphone.client;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.PocketPhone;
import com.dynacrown.pocketphone.phone.Key;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * Which key is which, asked of the game itself.
 *
 * <p>The numbers the game gives its keys and mouse buttons are not the same in every version:
 * 26.1 counts as GLFW does (Escape is 256, the left button 0), 26.4 as SDL does (Escape is 41,
 * the left button 1). So no number is written down here. Every key is looked up by its name in
 * the game's own table when the game starts, and the left button is whatever the game says it is.
 */
final class McKeys {
	private static final Map<Integer, Key> KEYS = new HashMap<>();
	/** Names the game's table did not have; empty when all is well. */
	static final List<String> MISSING = new ArrayList<>();
	private static final Method IS_LEFT = method(MouseButtonEvent.class, "isLeftMouse");
	private static final Method IS_ESCAPE = method(KeyEvent.class, "isEscape");
	private static final int LEFT = number("MOUSE_BUTTON_LEFT");

	static {
		put(Key.ESCAPE, "KEY_ESCAPE");
		put(Key.ENTER, "KEY_RETURN", "KEY_ENTER");
		put(Key.BACKSPACE, "KEY_BACKSPACE");
		put(Key.DELETE, "KEY_DELETE");
		put(Key.LEFT, "KEY_LEFT");
		put(Key.RIGHT, "KEY_RIGHT");
		put(Key.UP, "KEY_UP");
		put(Key.DOWN, "KEY_DOWN");
		put(Key.HOME, "KEY_HOME");
		put(Key.END, "KEY_END");
		put(Key.TAB, "KEY_TAB");
		put(Key.W, "KEY_W");
		put(Key.A, "KEY_A");
		put(Key.S, "KEY_S");
		put(Key.D, "KEY_D");
		put(Key.P, "KEY_P");
		put(Key.SPACE, "KEY_SPACE");
		// The Enter of the number block is Enter too; a keyboard without one is no loss.
		int pad = number("KEY_NUMPADENTER");
		if (pad != Integer.MIN_VALUE) KEYS.putIfAbsent(pad, Key.ENTER);
		if (!MISSING.isEmpty()) PocketPhone.LOGGER.warn("This version of the game has other names for some keys; the phone will not hear them: {}", MISSING);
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
		MISSING.add(names[0]);
	}

	/** The phone's name for a key the game reports, or null for a key the phone has no use for. */
	static Key of(KeyEvent e) {
		if (IS_ESCAPE != null) {
			try {
				if (Boolean.TRUE.equals(IS_ESCAPE.invoke(e))) return Key.ESCAPE;
			} catch (ReflectiveOperationException | RuntimeException ex) {
				// The table below knows Escape as well.
			}
		}
		return KEYS.get(e.key());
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
