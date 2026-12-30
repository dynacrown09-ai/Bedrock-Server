package com.dynacrown.realmlogin.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import com.dynacrown.realmlogin.RealmLogin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;

/**
 * Typing, as the game hands it out.
 *
 * <p>The game tells its keys apart from the text they make. Keys always arrive; text arrives
 * only while somebody has asked for it, which the game's own text boxes do when they are clicked.
 * The sign-in screen draws its text boxes itself, so it has to ask: without that, since 26.4 not one
 * letter reaches it.
 *
 * <p>Should the text still not come, the letters are made from the keys themselves (see
 * {@link #letter}). That knows less than the game does (no accents, no other alphabets), but a
 * password can be typed with it.
 */
final class McText {
	private static final Method START = managerMethod("startTextInput", Object.class);
	private static final Method STOP = managerMethod("stopTextInput", Object.class);
	/** SDL's own word on whether text is being handed out; null where the game does not run on SDL. */
	private static final Method SDL_ACTIVE = sdl("SDL_TextInputActive");
	private static final Method SDL_START = sdl("SDL_StartTextInput");
	/** What a key would type, as the game tells it since 26.4; null before. */
	private static final Method KEYCODE = keycode();
	private static final int CAPS = McKeys.number("MOD_CAPS_LOCK");
	private static final int SUPER = McKeys.number("MOD_SUPER");
	private static boolean told;

	private McText() {
	}

	private static Method managerMethod(String name, Class<?>... args) {
		try {
			return Minecraft.class.getMethod("textInputManager").getReturnType().getMethod(name, args);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static Method sdl(String name) {
		try {
			return Class.forName("org.lwjgl.sdl.SDLKeyboard").getMethod(name, long.class);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return null;
		}
	}

	private static Method keycode() {
		try {
			return KeyEvent.class.getMethod("keycode");
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static void problem(String what, Throwable e) {
		if (!told) RealmLogin.LOGGER.warn("{}: {}", what, e.toString());
		told = true;
	}

	/** Asks the game for text ({@code on}), in the name of {@code owner}, or says it is no longer wanted. */
	static void want(Minecraft mc, GuiEventListener owner, boolean on) {
		try {
			mc.onTextInputFocusChange(owner, on);
		} catch (RuntimeException | LinkageError e) {
			problem("The game could not be asked for text input", e);
		}
		// The same, said to the one who does it: the call above may want the owner to be a text box of the game's.
		try {
			Method m = on ? START : STOP;
			if (m != null) m.invoke(mc.textInputManager(), owner);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			problem("The game's text input could not be switched", e);
		}
		// And where the game runs on SDL, SDL itself has the last word.
		if (on && Boolean.FALSE.equals(active(mc))) {
			try {
				if (SDL_START != null) SDL_START.invoke(null, mc.getWindow().handle());
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				problem("SDL could not be asked for text input", e);
			}
		}
	}

	/** Whether text is being handed out right now; null where that cannot be told. */
	static Boolean active(Minecraft mc) {
		try {
			if (SDL_ACTIVE != null) return (Boolean) SDL_ACTIVE.invoke(null, mc.getWindow().handle());
			Object manager = mc.textInputManager();
			for (Field f : manager.getClass().getDeclaredFields()) {
				if (f.getType() == boolean.class && f.getName().toLowerCase(java.util.Locale.ROOT).contains("enabled")) {
					f.setAccessible(true);
					return f.getBoolean(manager);
				}
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// Not told, then.
		}
		return null;
	}

	/** Whether letters can be made from keys here: only where the game says what a key would type. */
	static boolean canMakeLetters() {
		return KEYCODE != null;
	}

	private static final String PLAIN = "1234567890-=[]\\;',./`";
	private static final String SHIFTED = "!@#$%^&*()_+{}|:\"<>?~";

	/**
	 * The text a key press makes by itself, or null when it makes none (an arrow, Enter, a key
	 * held with Control). Letters follow Shift and Caps Lock; the signs above the digits are those
	 * of the common US keyboard.
	 */
	static String letter(KeyEvent e) {
		if (KEYCODE == null) return null;
		try {
			int code = (Integer) KEYCODE.invoke(e);
			// Beyond the letters and signs lie the keys that type nothing: arrows, F keys, the number block.
			if (code < 0x20 || code == 0x7F || code >= 0x110000 || !Character.isValidCodePoint(code)) return null;
			int mods = e.modifiers();
			if (e.hasControlDown() || e.hasAltDown() || (SUPER != Integer.MIN_VALUE && (mods & SUPER) != 0)) return null;
			boolean shift = e.hasShiftDown();
			boolean caps = CAPS != Integer.MIN_VALUE && (mods & CAPS) != 0;
			if (Character.isLetter(code)) {
				return new String(Character.toChars(shift != caps ? Character.toUpperCase(code) : Character.toLowerCase(code)));
			}
			if (shift) {
				int at = PLAIN.indexOf(code);
				if (at >= 0) return String.valueOf(SHIFTED.charAt(at));
			}
			return new String(Character.toChars(code));
		} catch (ReflectiveOperationException | RuntimeException e2) {
			return null;
		}
	}
}
