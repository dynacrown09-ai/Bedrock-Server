package com.dynacrown.pocketphone.client;

import com.dynacrown.pocketphone.PocketPhone;
import com.dynacrown.pocketphone.phone.Phone;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * What goes on in the phone while it is in the pocket, small, in the top left corner of the game:
 * a call that rings or is on, with the keys that answer, mute and end it (a video call with the
 * other side's picture and the key that brings it up large), and a voice recording that runs.
 * Drawn with the rest of what the game shows over the world, so it is there while the player
 * walks, digs and builds.
 */
final class PocketHud implements HudElement {
	private static final McGfx GFX = new McGfx();
	private static boolean failed;
	private static int drawn;

	private PocketHud() {
	}

	static void register() {
		try {
			HudElementRegistry.addLast(PocketPhone.id("call_in_pocket"), new PocketHud());
		} catch (RuntimeException | LinkageError e) {
			PocketPhone.LOGGER.warn("A video call cannot be shown while the phone is in the pocket: {}", e.toString());
		}
	}

	/** For the test in the game: how many times the small picture has been drawn. */
	static int drawn() {
		return drawn;
	}

	// Two shapes of the same method: the game calls the one its version knows.

	public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
		draw(g);
	}

	public void extractRenderState(GuiGraphicsExtractor g) {
		draw(g);
	}

	private static void draw(GuiGraphicsExtractor g) {
		Phone phone = PocketPhoneClient.phone();
		if (failed || phone == null || PocketPhoneClient.screenShown() || !phone.pocketShows()) return;
		try {
			Minecraft mc = Minecraft.getInstance();
			int gui = Math.max(1, mc.getWindow().getGuiScale());
			// Five eighths of the size the phone itself has in this window, in half pixels of the monitor:
			// about a third of the window's height, and its words can still be read in a small window.
			int whole = Math.max(1, (mc.getWindow().getHeight() - 8) / (Phone.H + 2 * Phone.BEZEL));
			float each = Math.max(1f, Math.round(whole * 1.25f) / 2f);
			int fine = (int) Math.ceil(each);
			float s = each / gui;
			g.pose().pushMatrix();
			g.pose().translate(6 * s, 6 * s);
			g.pose().scale(s, s);
			GFX.begin(g, mc.font, fine);
			try {
				phone.renderPocket(GFX);
			} finally {
				GFX.end();
				g.pose().popMatrix();
			}
			drawn++;
		} catch (RuntimeException e) {
			// Better no small picture than no game: say why, once.
			failed = true;
			PocketPhone.LOGGER.error("The video call could not be shown in the corner", e);
		}
	}
}
