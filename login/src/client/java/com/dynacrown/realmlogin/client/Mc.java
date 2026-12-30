package com.dynacrown.realmlogin.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import com.dynacrown.realmlogin.RealmLogin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Where the game keeps its screen differs by version (Minecraft.setScreen in older ones,
 * Minecraft.gui.setScreen in newer). It is found by looking, so one source builds for all.
 */
final class Mc {
	private static Method setScreen;
	private static Object setScreenOn;
	private static boolean told;

	private Mc() {
	}

	private static Method method(Object on, String name, Class<?>... args) {
		if (on == null) return null;
		try {
			return on.getClass().getMethod(name, args);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** Shows a screen, or with null none. */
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
			RealmLogin.LOGGER.error("The sign-in screen could not be shown", e);
			return false;
		}
		if (!told) RealmLogin.LOGGER.error("This version of the game has no way known to the sign-in to show a screen");
		told = true;
		return false;
	}

	/** The screen that is showing, or null. */
	static Screen screen(Minecraft mc) {
		Object s = null;
		try {
			Field f = mc.getClass().getField("screen");
			s = f.get(mc);
		} catch (ReflectiveOperationException | RuntimeException e) {
			Method m = method(mc.gui, "screen");
			try {
				if (m != null) s = m.invoke(mc.gui);
			} catch (ReflectiveOperationException | RuntimeException e2) {
				// No screen known.
			}
		}
		return s instanceof Screen ? (Screen) s : null;
	}
}
