package com.dynacrown.realmlogin.client;

import com.dynacrown.realmlogin.LoginPackets;
import com.dynacrown.realmlogin.RealmLogin;
import com.dynacrown.realmlogin.core.Wire;
import com.dynacrown.realmlogin.ui.LoginForm;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The player's side of the sign-in: when the server says a password is needed, the screen comes
 * up and stays up until the server says the player is in. The screen is for the eyes only: it is
 * the server that holds the player back, whatever a game shows.
 */
public final class RealmLoginClient implements ClientModInitializer {
	/** The form while the server holds us; null otherwise. */
	private static LoginForm form;
	private static LoginScreen screen;
	/** For how many ticks another screen has stood where ours should. */
	private static int covered;

	@Override
	public void onInitializeClient() {
		listen();
		ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> mc.execute(RealmLoginClient::drop));
		ClientTickEvents.END_CLIENT_TICK.register(RealmLoginClient::tick);
	}

	/** From here on the game tells every server it joins that it has this mod, and hears what the server says. */
	private static void listen() {
		ClientPlayNetworking.registerGlobalReceiver(LoginPackets.ToClient.TYPE, (packet, context) -> {
			String text = packet.text();
			Minecraft mc = context.client();
			mc.execute(() -> received(mc, text));
		});
	}

	/**
	 * For the test in the game: be, for the servers joined from now on, a game that does not have
	 * this mod (true), or the game it is (false). To be called between two servers, not on one.
	 */
	public static void plain(boolean plain) {
		if (plain) ClientPlayNetworking.unregisterGlobalReceiver(LoginPackets.ToClient.TYPE.id());
		else listen();
	}

	private static void send(String text) {
		try {
			if (ClientPlayNetworking.canSend(LoginPackets.ToServer.TYPE)) ClientPlayNetworking.send(new LoginPackets.ToServer(text));
		} catch (RuntimeException e) {
			RealmLogin.LOGGER.warn("The sign-in could not reach the server: {}", e.toString());
		}
	}

	private static void received(Minecraft mc, String text) {
		String[] p = Wire.split(text);
		long now = System.currentTimeMillis();
		if (Wire.NEED.equals(p[0])) {
			if (form == null) {
				form = new LoginForm(RealmLoginClient::send);
				screen = null;
			}
			// The game's own screen for loading the world may still stand: the tick puts ours up when it has gone.
			form.receive(text, now);
			if (Mc.screen(mc) == null) show(mc);
			return;
		}
		if (form == null) return;
		form.receive(text, now);
		if (form.done()) {
			Screen ours = screen;
			drop();
			if (ours != null && Mc.screen(mc) == ours) Mc.setScreen(mc, null);
		}
	}

	private static void show(Minecraft mc) {
		if (form == null) return;
		if (screen == null) screen = new LoginScreen(form);
		if (Mc.screen(mc) != screen) Mc.setScreen(mc, screen);
		covered = 0;
	}

	private static void drop() {
		form = null;
		screen = null;
		covered = 0;
	}

	/** Should the screen have gone while the server still waits (the game closes screens of its own accord at times), it comes back. */
	private static void tick(Minecraft mc) {
		if (form == null) return;
		if (mc.player == null) {
			drop();
			return;
		}
		Screen now = Mc.screen(mc);
		if (now == screen && screen != null) {
			covered = 0;
			return;
		}
		// A screen of the game's own (loading the world, say) may finish first; none stays for long.
		if (now == null || ++covered > 40) show(mc);
	}

	/** For the test in the game: "register", "login", or "" when no sign-in is asked. */
	public static String asked() {
		LoginForm f = form;
		return f == null ? "" : f.register() ? "register" : "login";
	}

	/** For the test in the game: the form, or null. */
	public static LoginForm form() {
		return form;
	}

	/** For the test in the game: the screen that is showing, whoever's it is; null when none. */
	public static Screen screen(Minecraft mc) {
		return Mc.screen(mc);
	}

	/** For the test in the game: whether the sign-in screen is the one showing. */
	public static boolean showing(Minecraft mc) {
		return screen != null && Mc.screen(mc) == screen;
	}
}
