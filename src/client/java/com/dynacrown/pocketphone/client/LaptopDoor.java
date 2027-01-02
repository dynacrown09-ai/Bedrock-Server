package com.dynacrown.pocketphone.client;

import com.dynacrown.pocketphone.PocketPhone;
import com.dynacrown.pocketphone.phone.DeskPhotos;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.apps.TokApp;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The phone's door for the Dyna Laptop mod on the same computer: the laptop's browser shows the
 * phone, with DynaTok open, inside the page dynatok.com. The laptop looks this class up by its
 * name and speaks to it only in numbers and text, so neither mod needs the other's classes.
 *
 * <p>It is the same phone as the one in the pocket: what is watched, liked and posted here is
 * watched, liked and posted there. But the page shows DynaTok alone: no frame, no status bar, no
 * home bar, and no way from it to the rest of the phone ({@link Phone#guest}).
 *
 * <p>A second page, photos.dyna, shows the phone's photos and videos, laid out for the laptop's
 * screen ({@link DeskPhotos}). They are the files the phone's Photos app shows; nothing is sent.
 */
public final class LaptopDoor {
	private static final McGfx GFX = new McGfx();
	private static boolean shown, down, failed;
	/** The page of the photos is up, instead of DynaTok. */
	private static boolean album;
	private static DeskPhotos photos;
	private static Phone photosOf;
	private static float originX, originY, scale = 1;

	private LaptopDoor() {
	}

	/** True when there is a phone to show and it is not out already. */
	public static boolean ready() {
		return !failed && PocketPhoneClient.phone() != null && !PocketPhoneClient.screenShown();
	}

	/** Why the page cannot be shown, in two short lines with a line break between them; empty when it can. */
	public static String why() {
		Phone p = PocketPhoneClient.phone();
		if (failed) return "This page could not be shown.\nOpen it on your phone instead.";
		if (p == null) return "Your Pocket Phone is not ready.\nJoin a world first.";
		if (PocketPhoneClient.screenShown()) return "Your phone is out.\nPut it away first.";
		return "";
	}

	/** For the tests in the game: the folder this phone keeps its photos ("photos") and videos ("videos") in. */
	public static String folder() {
		Phone p = PocketPhoneClient.phone();
		return p == null ? "" : String.valueOf(p.host.dataDir());
	}

	/** For the tests in the game: what the page shows. */
	public static String state() {
		Phone p = PocketPhoneClient.phone();
		if (p == null) return "no phone";
		if (album) return "album=true " + (photos == null ? "" : photos.state());
		return "shown=" + shown + " guest=" + p.guest() + " app=" + p.current().usageName() + " root=" + p.guestRoot() + " locked=" + p.locked();
	}

	/**
	 * Another page than DynaTok came onto the laptop's screen, or left it. {@code what} is
	 * "photos" (the phone's photos and videos) or "dynatok". One page is up at a time.
	 */
	public static void show(String what, boolean on) {
		if ("dynatok".equals(what)) {
			shown(on);
			return;
		}
		Phone p = PocketPhoneClient.phone();
		if (p == null || !"photos".equals(what) || on == album) return;
		try {
			if (on) {
				if (shown) shown(false);
				if (photos == null || photosOf != p) {
					photos = new DeskPhotos(p);
					photosOf = p;
				}
				photos.opened();
			} else if (photos != null) {
				photos.closed();
			}
			album = on;
			down = false;
		} catch (RuntimeException e) {
			failed = true;
			PocketPhone.LOGGER.error("The phone's photos could not be shown on the laptop", e);
		}
	}

	/** Puts DynaTok into the page: the phone, with DynaTok alone. */
	private static void enter(Phone p) {
		p.open();
		// A page has no lock screen to swipe away; a passcode, where one is set, is still asked for.
		p.unlock();
		// DynaTok alone: the phone behind it cannot be reached from the page.
		p.guest(new TokApp());
	}

	/** The page came onto the laptop's screen, or left it. */
	public static void shown(boolean on) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || on == shown) return;
		if (on && album) show("photos", false);
		shown = on;
		down = false;
		try {
			if (on) {
				enter(p);
			} else {
				p.guestEnd();
				p.close();
			}
		} catch (RuntimeException e) {
			failed = true;
			PocketPhone.LOGGER.error("The phone could not be shown on the laptop", e);
		}
	}

	private static int px(double screenX) {
		return (int) Math.floor((screenX - originX) / scale);
	}

	private static int py(double screenY) {
		return (int) Math.floor((screenY - originY) / scale);
	}

	/**
	 * Draws the phone into that rectangle of the game's screen, as high as the rectangle is and in
	 * its middle. {@code graphics} is what the game gave the laptop's screen to draw with.
	 */
	public static void draw(Object graphics, int x, int y, int w, int h, int mx, int my) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed || !(graphics instanceof GuiGraphicsExtractor g)) return;
		Minecraft mc = Minecraft.getInstance();
		if (album) {
			// The photos: the page's own pixels, nothing of the phone around them.
			if (photos == null || photosOf != p) return;
			scale = 1;
			originX = x;
			originY = y;
			g.pose().pushMatrix();
			g.pose().translate(originX, originY);
			GFX.begin(g, mc.font, Math.max(1, mc.getWindow().getGuiScale()));
			try {
				photos.render(GFX, w, h, mx - x, my - y);
			} catch (RuntimeException e) {
				failed = true;
				PocketPhone.LOGGER.error("The phone's photos could not be drawn on the laptop", e);
			} finally {
				GFX.end();
				g.pose().popMatrix();
			}
			return;
		}
		if (!shown) return;
		if (!p.guest()) {
			// The phone was taken out of the pocket while the page was up, and is put away again: DynaTok comes back.
			try {
				enter(p);
			} catch (RuntimeException e) {
				failed = true;
				PocketPhone.LOGGER.error("The phone could not be shown on the laptop", e);
				return;
			}
		}
		// Only what lies between the status bar and the home bar is the page: DynaTok without the phone around it.
		int pageH = Phone.BOTTOM - Phone.STATUS_H;
		scale = Math.min(h / (float) pageH, w / (float) Phone.W);
		originX = x + (w - Phone.W * scale) / 2f;
		originY = y + (h - pageH * scale) / 2f - Phone.STATUS_H * scale;
		int fine = Math.max(1, Math.round(scale * Math.max(1, mc.getWindow().getGuiScale())));
		if (down) p.mouseMove(px(mx), py(my));
		g.pose().pushMatrix();
		g.pose().translate(originX, originY);
		g.pose().scale(scale, scale);
		GFX.begin(g, mc.font, fine);
		try {
			p.render(GFX, px(mx), py(my));
		} catch (RuntimeException e) {
			failed = true;
			PocketPhone.LOGGER.error("The phone could not be drawn on the laptop", e);
		} finally {
			GFX.end();
			g.pose().popMatrix();
		}
	}

	/** The mouse went down at that place of the game's screen. */
	public static void down(int x, int y) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed) return;
		if (album) {
			down = true;
			if (photos != null) safely(() -> photos.down(px(x), py(y)));
			return;
		}
		if (!shown) return;
		down = true;
		safely(() -> p.mouseDown(px(x), py(y)));
	}

	public static void up(int x, int y) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed || !down) return;
		if (album) {
			down = false;
			if (photos != null) safely(() -> photos.up(px(x), py(y)));
			return;
		}
		if (!shown) return;
		down = false;
		safely(() -> p.mouseUp(px(x), py(y)));
	}

	public static void scroll(int x, int y, int lines) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed) return;
		if (album) {
			if (photos != null) safely(() -> photos.scroll(px(x), py(y), lines));
			return;
		}
		if (!shown) return;
		safely(() -> p.scroll(px(x), py(y), lines * 1.5));
	}

	/** A key by its name (ENTER, BACKSPACE, LEFT, ...). True when the phone took it. Escape is left to the laptop. */
	public static boolean key(String name) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed || "ESCAPE".equals(name)) return false;
		if (!album && !shown) return false;
		try {
			Key k = Key.valueOf(name);
			if (album) return photos != null && photos.key(k);
			return p.key(k);
		} catch (RuntimeException e) {
			return false;
		}
	}

	public static void typed(String text) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed || text == null || text.isEmpty()) return;
		if (album) {
			// Two letters are keys of the page: space stops and starts a video, M silences it.
			Key k = text.equals(" ") ? Key.SPACE : text.equalsIgnoreCase("m") ? Key.M : null;
			if (k != null && photos != null) safely(() -> photos.key(k));
			return;
		}
		if (!shown) return;
		safely(() -> p.typed(text));
	}

	private static void safely(Runnable r) {
		try {
			r.run();
		} catch (RuntimeException e) {
			failed = true;
			PocketPhone.LOGGER.error("The phone on the laptop failed", e);
		}
	}
}
