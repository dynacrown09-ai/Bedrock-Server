package com.dynacrown.pocketphone.client;

import com.dynacrown.pocketphone.PocketPhone;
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
 * watched, liked and posted there.
 */
public final class LaptopDoor {
	private static final McGfx GFX = new McGfx();
	private static boolean shown, down, failed;
	private static float originX, originY, scale = 1;

	private LaptopDoor() {
	}

	/** True when there is a phone to show and it is not out already. */
	public static boolean ready() {
		return !failed && PocketPhoneClient.phone() != null && !PocketPhoneClient.screenShown();
	}

	/** The page came onto the laptop's screen, or left it. */
	public static void shown(boolean on) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || on == shown) return;
		shown = on;
		down = false;
		try {
			if (on) {
				p.open();
				// A page has no lock screen to swipe away; a passcode, where one is set, is still asked for.
				p.unlock();
				if (!(p.current() instanceof TokApp)) {
					p.goHome();
					p.launch(new TokApp());
				}
			} else {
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
		if (p == null || failed || !shown || !(graphics instanceof GuiGraphicsExtractor g)) return;
		Minecraft mc = Minecraft.getInstance();
		int bodyW = Phone.W + 2 * Phone.BEZEL, bodyH = Phone.H + 2 * Phone.BEZEL;
		scale = Math.min(h / (float) bodyH, w / (float) bodyW);
		originX = x + (w - Phone.W * scale) / 2f;
		originY = y + (h - Phone.H * scale) / 2f;
		int fine = Math.max(1, Math.round(scale * Math.max(1, mc.getWindow().getGuiScale())));
		if (down) p.mouseMove(px(mx), py(my));
		g.pose().pushMatrix();
		g.pose().translate(originX, originY);
		g.pose().scale(scale, scale);
		GFX.begin(g, mc.font, fine);
		try {
			p.room(Phone.BEZEL, Phone.BEZEL);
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
		if (p == null || failed || !shown) return;
		down = true;
		safely(() -> p.mouseDown(px(x), py(y)));
	}

	public static void up(int x, int y) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed || !shown || !down) return;
		down = false;
		safely(() -> p.mouseUp(px(x), py(y)));
	}

	public static void scroll(int x, int y, int lines) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed || !shown) return;
		safely(() -> p.scroll(px(x), py(y), lines * 1.5));
	}

	/** A key by its name (ENTER, BACKSPACE, LEFT, ...). True when the phone took it. Escape is left to the laptop. */
	public static boolean key(String name) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed || !shown || "ESCAPE".equals(name)) return false;
		try {
			Key k = Key.valueOf(name);
			return p.key(k);
		} catch (RuntimeException e) {
			return false;
		}
	}

	public static void typed(String text) {
		Phone p = PocketPhoneClient.phone();
		if (p == null || failed || !shown || text == null || text.isEmpty()) return;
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
