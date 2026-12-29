package com.dynacrown.pocketphone.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import com.dynacrown.pocketphone.PocketPhone;

import com.mojang.blaze3d.pipeline.RenderTarget;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;

/**
 * The few places where the game's versions differ in name or in shape. They are found by looking
 * (reflection) instead of by name in the source, so that one source builds for every version; and
 * each is tried once, said in the log if it is missing, and then left alone.
 */
final class Mc {
	private Mc() {
	}

	private static Method setScreen;
	private static Object setScreenOn;
	private static boolean toldScreen, toldToast, toldSound, toldTarget;

	private static Method method(Object on, String name, Class<?>... args) {
		if (on == null) return null;
		try {
			return on.getClass().getMethod(name, args);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static Object field(Object on, String name) {
		if (on == null) return null;
		try {
			Field f = on.getClass().getField(name);
			return f.get(on);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	private static Object call(Object on, String name) {
		Method m = method(on, name);
		if (m == null) return null;
		try {
			return m.invoke(on);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** Shows a screen, or with null none. Older versions: Minecraft.setScreen; newer: Minecraft.gui.setScreen. */
	static boolean setScreen(Minecraft mc, Screen screen) {
		try {
			if (setScreen == null) {
				setScreen = method(mc, "setScreen", Screen.class);
				setScreenOn = mc;
				if (setScreen == null) {
					setScreenOn = mc.gui;
					setScreen = method(setScreenOn, "setScreen", Screen.class);
				}
			}
			if (setScreen != null) {
				setScreen.invoke(setScreenOn, screen);
				return true;
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			PocketPhone.LOGGER.error("The phone's screen could not be shown", e);
			return false;
		}
		if (!toldScreen) PocketPhone.LOGGER.error("This version of the game has no way known to the phone to show a screen");
		toldScreen = true;
		return false;
	}

	/** The screen that is showing, or null. */
	static Screen screen(Minecraft mc) {
		Object s = field(mc, "screen");
		if (s == null) s = call(mc.gui, "screen");
		return s instanceof Screen ? (Screen) s : null;
	}

	/** A notice in the corner of the game's own screen. */
	static void toast(Minecraft mc, String title, String body) {
		try {
			Object manager = call(mc, "getToastManager");
			if (manager == null) manager = call(mc.gui, "toastManager");
			if (manager instanceof ToastManager) {
				SystemToast.add((ToastManager) manager, SystemToast.SystemToastId.PERIODIC_NOTIFICATION, Component.literal(title), Component.literal(body == null ? "" : body));
				return;
			}
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.warn("A phone notice could not be shown: {}", e.toString());
			return;
		}
		if (!toldToast) PocketPhone.LOGGER.warn("This version of the game has no way known to the phone to show a notice");
		toldToast = true;
	}

	/** Plays one of the game's own sounds as the screen's buttons do: not from a place in the world. */
	static void sound(Minecraft mc, Holder<SoundEvent> sound, float pitch) {
		try {
			// The ways of making such a sound differ by version: (sound), (sound, pitch), (sound, pitch, volume). The fullest is taken.
			Method best = null;
			for (Method m : SimpleSoundInstance.class.getMethods()) {
				Class<?>[] p = m.getParameterTypes();
				if (!m.getName().equals("forUI") || p.length < 1 || p.length > 3 || p[0] != Holder.class) continue;
				if (p.length > 1 && p[1] != float.class) continue;
				if (p.length > 2 && p[2] != float.class) continue;
				if (best == null || p.length > best.getParameterCount()) best = m;
			}
			if (best != null) {
				int n = best.getParameterCount();
				Object made = n == 1 ? best.invoke(null, sound) : n == 2 ? best.invoke(null, sound, pitch) : best.invoke(null, sound, pitch, 0.6f);
				if (made instanceof SoundInstance) {
					mc.getSoundManager().play((SoundInstance) made);
					return;
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			if (!toldSound) PocketPhone.LOGGER.warn("A phone sound could not be played: {}", e.toString());
			toldSound = true;
			return;
		}
		if (!toldSound) PocketPhone.LOGGER.warn("This version of the game has no way known to the phone to play a sound");
		toldSound = true;
	}

	/** Where the game draws its picture: what a photo is taken of. Null if this version keeps it somewhere the phone does not know. */
	static RenderTarget mainTarget(Minecraft mc) {
		for (Object on : new Object[] {mc, mc.gameRenderer}) {
			if (on == null) continue;
			try {
				for (Method m : on.getClass().getMethods()) {
					if (m.getParameterCount() == 0 && RenderTarget.class.isAssignableFrom(m.getReturnType()) && m.getName().toLowerCase(java.util.Locale.ROOT).contains("main")) {
						Object t = m.invoke(on);
						if (t instanceof RenderTarget) return (RenderTarget) t;
					}
				}
				for (Field f : on.getClass().getFields()) {
					if (RenderTarget.class.isAssignableFrom(f.getType()) && f.getName().toLowerCase(java.util.Locale.ROOT).contains("main")) {
						Object t = f.get(on);
						if (t instanceof RenderTarget) return (RenderTarget) t;
					}
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				// Try the next place.
			}
		}
		if (!toldTarget) PocketPhone.LOGGER.warn("This version of the game keeps its picture where the phone's camera does not find it");
		toldTarget = true;
		return null;
	}

	/** The name of the biome at the player's feet, as "minecraft:plains", or null. */
	static String biome(Object level, Object blockPos, int x, int y, int z) {
		try {
			Object holder = null;
			Method m = method(level, "getBiome", blockPos.getClass());
			if (m != null) holder = m.invoke(level, blockPos);
			else {
				m = method(level, "getBiome", int.class, int.class, int.class);
				if (m != null) holder = m.invoke(level, x, y, z);
			}
			if (holder instanceof Holder<?> h) {
				return h.unwrapKey().map(k -> k.identifier().toString()).orElse(null);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// No biome known.
		}
		return null;
	}

	/** The address of the server we are on, or null in a world of our own. */
	static String serverAddress(Minecraft mc) {
		Object data = mc.getCurrentServer();
		Object ip = field(data, "ip");
		return ip == null ? null : ip.toString();
	}
}
