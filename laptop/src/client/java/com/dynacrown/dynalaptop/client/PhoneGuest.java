package com.dynacrown.dynalaptop.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

import com.dynacrown.dynalaptop.DynaLaptop;
import com.dynacrown.dynalaptop.ui.Guest;
import com.dynacrown.dynalaptop.ui.Os;
import com.dynacrown.dynalaptop.ui.Surface;

/**
 * DynaTok in the laptop's browser: the Pocket Phone mod's own phone, drawn inside the page, where
 * that mod is on this computer. Its door is looked up by name; without it there is no guest and
 * the browser says where DynaTok comes from.
 */
final class PhoneGuest implements Guest {
	private static final String DOOR = "com.dynacrown.pocketphone.client.LaptopDoor";
	private final MethodHandle ready, shown, draw, down, up, scroll, key, typed;
	private int x, y;
	private boolean broken;

	private PhoneGuest(Class<?> door) throws ReflectiveOperationException {
		MethodHandles.Lookup l = MethodHandles.publicLookup();
		ready = l.findStatic(door, "ready", MethodType.methodType(boolean.class));
		shown = l.findStatic(door, "shown", MethodType.methodType(void.class, boolean.class));
		draw = l.findStatic(door, "draw", MethodType.methodType(void.class, Object.class, int.class, int.class, int.class, int.class, int.class, int.class));
		down = l.findStatic(door, "down", MethodType.methodType(void.class, int.class, int.class));
		up = l.findStatic(door, "up", MethodType.methodType(void.class, int.class, int.class));
		scroll = l.findStatic(door, "scroll", MethodType.methodType(void.class, int.class, int.class, int.class));
		key = l.findStatic(door, "key", MethodType.methodType(boolean.class, String.class));
		typed = l.findStatic(door, "typed", MethodType.methodType(void.class, String.class));
	}

	/** The guest, or null where there is no Pocket Phone mod (or one too old to have the door). */
	static PhoneGuest find() {
		try {
			return new PhoneGuest(Class.forName(DOOR));
		} catch (ClassNotFoundException e) {
			return null;
		} catch (ReflectiveOperationException | LinkageError e) {
			DynaLaptop.LOGGER.warn("The Pocket Phone is here, but DynaTok cannot be shown on the laptop: {}", e.toString());
			return null;
		}
	}

	private void failed(Throwable e) {
		if (!broken) DynaLaptop.LOGGER.warn("DynaTok on the laptop failed: {}", e.toString());
		broken = true;
	}

	private boolean ready() {
		if (broken) return false;
		try {
			return (boolean) ready.invokeExact();
		} catch (Throwable e) {
			failed(e);
			return false;
		}
	}

	@Override
	public void draw(Surface s, int x, int y, int w, int h, int mx, int my) {
		this.x = x;
		this.y = y;
		s.fill(x, y, w, h, 0xFF101218);
		if (!ready() || !(s instanceof McSurface mc)) {
			String one = broken ? "DynaTok could not be shown." : "Your Pocket Phone is not ready.", two = broken ? "Open it on your phone instead." : "Put it away, or join a server with the mod.";
			s.text(one, x + (w - s.textWidth(one)) / 2, y + h / 2 - 10, 0xFFFFFFFF);
			s.text(two, x + (w - s.textWidth(two)) / 2, y + h / 2 + 2, 0xFF9AA3B2);
			return;
		}
		if (h < 150) {
			String[] hint = {"DynaTok", "", "This is your phone.", "For a larger", "picture, fill the", "window: the", "middle button", "at the top right."};
			for (int i = 0; i < hint.length; i++) s.text(hint[i], x + 6, y + 6 + i * Surface.LINE, i == 0 ? 0xFFFFFFFF : 0xFF9AA3B2);
		}
		try {
			draw.invokeExact((Object) mc.graphics(), x, y, w, h, mx, my);
		} catch (Throwable e) {
			failed(e);
		}
		// The phone drew in layers of its own: what the laptop draws next begins a new one.
		mc.broke();
	}

	@Override
	public void down(int px, int py) {
		if (broken) return;
		try {
			down.invokeExact(x + px, y + py);
		} catch (Throwable e) {
			failed(e);
		}
	}

	@Override
	public void up(int px, int py) {
		if (broken) return;
		try {
			up.invokeExact(x + px, y + py);
		} catch (Throwable e) {
			failed(e);
		}
	}

	@Override
	public void scroll(int px, int py, int lines) {
		if (broken) return;
		try {
			scroll.invokeExact(x + px, y + py, lines);
		} catch (Throwable e) {
			failed(e);
		}
	}

	@Override
	public boolean key(Os.Key k) {
		if (broken) return false;
		try {
			return (boolean) key.invokeExact(k.name());
		} catch (Throwable e) {
			failed(e);
			return false;
		}
	}

	@Override
	public void typed(String text) {
		if (broken) return;
		try {
			typed.invokeExact(text);
		} catch (Throwable e) {
			failed(e);
		}
	}

	@Override
	public void shown(boolean on) {
		try {
			shown.invokeExact(on);
		} catch (Throwable e) {
			failed(e);
		}
	}
}
