package com.dynacrown.pocketphone.client;

import com.dynacrown.pocketphone.McLocks;
import com.dynacrown.pocketphone.PhonePackets;
import com.dynacrown.pocketphone.PocketPhone;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Phone;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * The player's side: the phone itself. One phone for each time a world is entered; it ticks with
 * the game whether it is in the hand or in the pocket, so that messages and calls arrive, and it
 * is shown by a right click with the item or by its key.
 */
public class PocketPhoneClient implements ClientModInitializer {

	private static McHost host;
	private static Phone phone;
	private static PhoneScreen screen;
	private static KeyMapping openKey;
	/** The name of the phone's key in the game's controls. Not the name 0.2.0 used: what was saved under that one was wrong on 26.4. */
	public static final String OPEN_KEY = "key.pocketphone.phone";
	/** Ticks until the camera's picture is taken, and until the phone comes back after it; -1 when neither is due. */
	private static int shotIn = -1, reopenIn = -1;
	private static boolean told;

	@Override
	public void onInitializeClient() {
		PocketPhone.openOnClient = PocketPhoneClient::rightClick;
		try {
			// The letter K: free in the game as it comes (O, the key before, became the game's own
			// Friends List in 26.4). It can be changed in the game's controls. Its number is asked
			// of the game: it is not the same in every version.
			int k = McKeys.number("KEY_K");
			if (k == Integer.MIN_VALUE) k = -1;
			openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(OPEN_KEY, k, KeyMapping.Category.MISC));
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.warn("The phone gets no key of its own: {}", e.toString());
		}
		ClientPlayNetworking.registerGlobalReceiver(PhonePackets.ToClient.TYPE, (packet, context) -> {
			if (phone == null) return;
			try {
				phone.onPacket(packet.json());
			} catch (RuntimeException e) {
				PocketPhone.LOGGER.warn("The phone could not read a packet: {}", e.toString());
			}
		});
		ClientPlayConnectionEvents.JOIN.register((listener, sender, mc) -> entered(mc));
		ClientPlayConnectionEvents.DISCONNECT.register((listener, mc) -> left());
		ClientTickEvents.END_CLIENT_TICK.register(PocketPhoneClient::tick);
	}

	/** A world was entered: a phone for it. */
	private static void entered(Minecraft mc) {
		left();
		try {
			host = new McHost(mc);
			phone = new Phone(host);
			phone.connected();
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.error("The phone could not be started", e);
			phone = null;
			host = null;
		}
	}

	private static void left() {
		Phone old = phone;
		phone = null;
		screen = null;
		shotIn = reopenIn = -1;
		if (old != null) {
			try {
				// Music stops and a recording that runs is kept: the phone does not come along to the next world.
				old.shutDown();
				old.close();
			} catch (RuntimeException e) {
				PocketPhone.LOGGER.error("The phone could not be put away", e);
			}
		}
		if (host != null) host.stop();
		host = null;
	}

	private static void tick(Minecraft mc) {
		if (phone == null || mc.player == null) return;
		try {
			if (openKey != null) {
				while (openKey.consumeClick()) open();
			}
			phone.tick();
			host.cameraTick(screen != null);
			if (shotIn >= 0 && shotIn-- == 0) {
				// The phone is out of the picture by now. It comes back when the photo is kept, or shortly after if it cannot be.
				reopenIn = 30;
				host.shoot(() -> reopenIn = Math.min(reopenIn, 1));
			}
			if (reopenIn >= 0 && reopenIn-- == 0) show(true);
		} catch (RuntimeException e) {
			if (!told) PocketPhone.LOGGER.error("The phone stumbled", e);
			told = true;
		}
	}

	/**
	 * A right click with the phone. Crouching and aimed at a door or a chest it is DynaLock's: the
	 * server puts a lock on, or sends the phone to the lock that is there, and the phone stays in the
	 * hand meanwhile.
	 */
	private static void rightClick() {
		Minecraft mc = Minecraft.getInstance();
		try {
			if (mc.player != null && mc.level != null && mc.player.isShiftKeyDown() && serverHasMod() && mc.hitResult instanceof BlockHitResult hit
					&& hit.getType() == HitResult.Type.BLOCK) {
				BlockPos pos = hit.getBlockPos();
				if (McLocks.kind(mc.level, pos, mc.level.getBlockState(pos)) != null) return;
			}
		} catch (RuntimeException e) {
			// Then it is a plain right click.
		}
		open();
	}

	/** The phone is taken out: by a right click, by its key, or because the server shows a lock. */
	static void open() {
		Minecraft mc = Minecraft.getInstance();
		if (phone == null || mc.player == null || screen != null || shotIn >= 0 || reopenIn >= 0) return;
		// What the game shows now, before the phone is in front of it, is what the camera will look at.
		host.look();
		show(false);
	}

	private static void show(boolean again) {
		Minecraft mc = Minecraft.getInstance();
		if (phone == null || mc.player == null) return;
		PhoneScreen s = new PhoneScreen(phone);
		if (again) phone.reopen();
		else phone.open();
		screen = s;
		if (!Mc.setScreen(mc, s)) {
			screen = null;
			phone.close();
			return;
		}
		PocketPhone.LOGGER.info("The phone is taken out");
	}

	/** For the test in the game: "away", "locked", "set-up" or "open". */
	public static String state() {
		if (phone == null || screen == null) return "away";
		if (phone.locked()) return "locked";
		return phone.cloud.ready() ? "open" : "set-up";
	}

	/** For the test in the game: whether the game hands out text right now: "on", "off" or "not told". */
	public static String textInput() {
		return PhoneScreen.textInput();
	}

	/** For the test in the game: whether letters are made from keys when the game's text does not come. */
	public static boolean lettersFromKeys() {
		return McText.canMakeLetters();
	}

	/** For the test in the game: what stands in the text box that is being typed in; null when there is none. */
	public static String typedText() {
		return phone == null ? null : phone.focusText();
	}

	/**
	 * For the test in the game: does on the phone what a tap in an app would do, and says what the
	 * phone knows afterwards. "torch on", "torch off", "pay in", "take out", "shop", "video", "money";
	 * and for the newer apps "locks", "lock open", "lock remove", "app", "music", "song", "record",
	 * "live on", "live off", "live".
	 */
	public static String test(String what) {
		if (phone == null) return "no phone";
		switch (what) {
			case "torch on" -> phone.torch(true);
			case "torch off" -> phone.torch(false);
			case "pay in" -> phone.bank.payIn(3, 0);
			case "take out" -> phone.bank.takeOut(3, 0);
			case "shop" -> phone.launch(new com.dynacrown.pocketphone.phone.apps.ShopSellApp());
			case "video" -> {
				java.util.List<String> clips = com.dynacrown.pocketphone.phone.Clip.list(com.dynacrown.pocketphone.phone.Clip.dir(host));
				if (clips.isEmpty()) return "no video";
				com.dynacrown.pocketphone.phone.Clip clip = com.dynacrown.pocketphone.phone.Clip.load(com.dynacrown.pocketphone.phone.Clip.dir(host), clips.get(0));
				if (clip == null) return "unreadable";
				int moving = 0;
				for (int i = 1; i < clip.frames.size(); i++) if (!java.util.Arrays.equals(clip.frames.get(i - 1), clip.frames.get(i))) moving++;
				phone.launch(new com.dynacrown.pocketphone.phone.apps.VideoApp(clips.get(0)));
				return clip.w + "x" + clip.h + ", " + clip.frames.size() + " pictures, " + moving + " of them new";
			}
			case "locks" -> {
				StringBuilder all = new StringBuilder().append(phone.locks.locks().size());
				for (com.dynacrown.pocketphone.phone.Locks.Lock l : phone.locks.locks()) {
					all.append(' ').append(l.label()).append(phone.locks.open(l) ? " (open)" : " (locked)");
				}
				return all.toString();
			}
			case "lock open" -> {
				// Open for everybody, for ten seconds.
				for (com.dynacrown.pocketphone.phone.Locks.Lock l : phone.locks.locks()) phone.locks.open(l.id, 10, "");
				return "asked";
			}
			case "lock remove" -> {
				for (com.dynacrown.pocketphone.phone.Locks.Lock l : new java.util.ArrayList<>(phone.locks.locks())) phone.locks.remove(l.id);
				return "asked";
			}
			case "app" -> {
				Object app = phone.current();
				return app == null ? "" : app.getClass().getSimpleName();
			}
			case "music" -> {
				phone.music.scan();
				if (phone.music.songs().isEmpty()) return "no songs";
				phone.music.play(0);
				return phone.music.songs().size() + " songs";
			}
			case "music stop" -> {
				phone.music.pause();
				return "stopped";
			}
			case "song" -> {
				com.dynacrown.pocketphone.phone.Deck deck = phone.music.deck;
				com.dynacrown.pocketphone.phone.Music.Song song = phone.music.current();
				return (song == null ? "none" : song.title) + ", " + deck.state() + ", " + deck.lengthMs() + " ms long, at " + deck.positionMs() + " ms"
						+ (deck.playing() ? ", playing" : "") + (deck.problem() == null || deck.problem().isEmpty() ? "" : ", " + deck.problem());
			}
			case "record" -> {
				String why = phone.recorder.start();
				if (why != null && !why.isEmpty()) return why;
				return "recording";
			}
			case "record stop" -> {
				com.dynacrown.pocketphone.phone.Recorder.Take take = phone.recorder.stop();
				return take == null ? "nothing kept" : "kept";
			}
			case "live on" -> {
				String why = phone.live.start("Game test");
				return why == null || why.isEmpty() ? "asked" : why;
			}
			case "live off" -> {
				phone.live.stop();
				return "asked";
			}
			case "live" -> {
				return (phone.live.live() ? "live" : "not live") + ", " + phone.live.framesSent() + " pictures sent" + (phone.live.note() == null || phone.live.note().isEmpty() ? "" : ", " + phone.live.note());
			}
			default -> {
			}
		}
		return "$" + phone.bank.dollars() + " torch " + phone.torch();
	}

	/** For the test in the game: what drawing the phone costs, as "0.42 ms, 1234 shapes". */
	public static String drawing() {
		PhoneScreen s = screen;
		if (s == null) return "not shown";
		return String.format(java.util.Locale.ROOT, "%.2f ms, %d shapes", s.drawMillis(), s.shapes());
	}

	/** The phone asks to be put away. */
	static void close() {
		Minecraft mc = Minecraft.getInstance();
		if (screen != null && Mc.screen(mc) == screen) Mc.setScreen(mc, null);
		else screenGone(screen);
	}

	/** The phone's screen is no longer shown, whoever took it away. */
	static void screenGone(PhoneScreen which) {
		if (which == null || which != screen) return;
		screen = null;
		PocketPhone.LOGGER.info("The phone is put away (drawing it took {} ms a picture, {} shapes; pictures as textures: {})", String.format(java.util.Locale.ROOT, "%.2f", which.drawMillis()), which.shapes(), McTex.state());
		McTex.releaseAll();
		if (phone != null) {
			try {
				phone.close();
			} catch (RuntimeException e) {
				PocketPhone.LOGGER.error("The phone could not be put away", e);
			}
		}
	}

	/** From the game, each time it has drawn the world and nothing over it yet. */
	public static void worldDrawn() {
		McHost h = host;
		if (h == null) return;
		try {
			h.worldDrawn();
		} catch (RuntimeException e) {
			if (!told) PocketPhone.LOGGER.error("The phone's camera stumbled", e);
			told = true;
		}
	}

	/** For the test in the game: whether large pictures go to the graphics card as textures, and how many did. */
	public static String textures() {
		return McTex.state();
	}

	public static int texturesDrawn() {
		return McTex.on() ? McTex.drawn() : -1;
	}

	/** For the test in the game: how large the camera's own picture is, and how large the newest photo. */
	public static String cameraSizes() {
		McHost h = host;
		return h == null ? "no phone" : h.sizes();
	}

	/** For the game test: live pictures taken so far, and how often the game offered one. */
	public static int[] cameraCounts() {
		McHost h = host;
		return h == null ? new int[] {0, 0} : new int[] {h.liveFrames(), h.draws()};
	}

	/** The camera: the phone steps out of the picture, the picture is taken, the phone comes back. */
	static void photo() {
		if (shotIn >= 0 || reopenIn >= 0) return;
		close();
		shotIn = 3;
	}

	static boolean serverHasMod() {
		try {
			return ClientPlayNetworking.canSend(PhonePackets.ToServer.TYPE);
		} catch (RuntimeException e) {
			return false;
		}
	}

	static void send(String json) {
		try {
			// Longer than the game lets a packet be would cost the connection: such a packet stays here.
			if (json == null || json.length() > Protocol.MAX_C2S_CHARS || json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 32_000) {
				PocketPhone.LOGGER.warn("A phone packet was too long to send");
				return;
			}
			if (ClientPlayNetworking.canSend(PhonePackets.ToServer.TYPE)) ClientPlayNetworking.send(new PhonePackets.ToServer(json));
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.warn("A phone packet could not be sent: {}", e.toString());
		}
	}
}
