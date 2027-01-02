package com.dynacrown.dynalaptop.client;

import com.dynacrown.dynalaptop.DynaLaptop;
import com.dynacrown.dynalaptop.LaptopPackets;
import com.dynacrown.dynalaptop.core.Wire;
import com.dynacrown.dynalaptop.ui.Os;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

/**
 * The player's side of the laptop: when the server says the player sat down at one, the screen
 * comes up; everything it shows was sent by the server, and everything done on it is asked of the
 * server.
 */
public final class DynaLaptopClient implements ClientModInitializer {
	/** The screen while the player sits at a laptop; null otherwise. */
	private static LaptopScreen screen;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(LaptopPackets.ToClient.TYPE, (packet, context) -> {
			String text = packet.text();
			Minecraft mc = context.client();
			mc.execute(() -> received(mc, text));
		});
		ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> mc.execute(() -> screen = null));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			// Should the game have put another screen in its place, the server is told the player got up.
			LaptopScreen s = screen;
			if (s != null && Mc.screen(mc) != s) gone(s);
		});
	}

	private static void send(String text) {
		// A longer line could not travel, and the server would not take it.
		if (text.length() > Wire.MAX_CHARS) return;
		try {
			if (ClientPlayNetworking.canSend(LaptopPackets.ToServer.TYPE)) ClientPlayNetworking.send(new LaptopPackets.ToServer(text));
		} catch (RuntimeException e) {
			DynaLaptop.LOGGER.warn("The laptop could not reach the server: {}", e.toString());
		}
	}

	private static void received(Minecraft mc, String text) {
		String[] p = Wire.split(text);
		if (Wire.OPEN.equals(p[0])) {
			Os os = new Os(DynaLaptopClient::send);
			// With the Pocket Phone mod on this computer, dynatok.com shows its DynaTok.
			PhoneGuest tok = PhoneGuest.find();
			if (tok != null) os.guest("dynatok", tok);
			// And photos.dyna its photos and videos.
			PhoneGuest album = PhoneGuest.find("photos");
			if (album != null) os.guest("photos", album);
			LaptopScreen s = new LaptopScreen(os);
			s.os.receive(text);
			screen = s;
			if (!Mc.setScreen(mc, s)) {
				screen = null;
				send(Wire.CLOSE);
			}
			return;
		}
		LaptopScreen s = screen;
		if (s == null) return;
		if (Wire.CLOSE.equals(p[0])) {
			// The server's word: the laptop was broken, or is too far away.
			screen = null;
			if (Mc.screen(mc) == s) Mc.setScreen(mc, null);
			return;
		}
		s.os.receive(text);
	}

	/** The screen is no longer shown: unless the laptop itself said so, the server is told. */
	static void gone(LaptopScreen s) {
		if (screen != s) return;
		screen = null;
		if (!s.os.off()) send(Wire.CLOSE);
	}

	/** For the test in the game: the name of the screen the game shows, or "" when it shows none. */
	public static String screenName(Minecraft mc) {
		Object s = Mc.screen(mc);
		return s == null ? "" : s.getClass().getSimpleName();
	}

	/** For the test in the game: the laptop's screen while it shows, or null. */
	public static Os os() {
		LaptopScreen s = screen;
		return s == null ? null : s.os;
	}
}
