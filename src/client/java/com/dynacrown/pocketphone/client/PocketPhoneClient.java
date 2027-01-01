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
	private static KeyMapping openKey, fillKey;
	/** The name, in the game's controls, of the key that shows a video call or a game as large as the window. */
	public static final String FILL_KEY = "key.pocketphone.full";
	/** For the test in the game: the other side of a call that only this phone knows of. */
	private static com.dynacrown.pocketphone.phone.Calls.Sender pretend;
	private static int pretendTicks;
	/** The name of the phone's key in the game's controls. Not the name 0.2.0 used: what was saved under that one was wrong on 26.4. */
	public static final String OPEN_KEY = "key.pocketphone.phone";
	/**
	 * The keys that work while the phone is in the pocket and the player walks: Y answers a call,
	 * U declines it or hangs up, M mutes, J starts the voice recorder and stops it. All four are
	 * letters the game leaves alone as it comes, and each can be changed in the game's controls.
	 */
	public static final String[] POCKET_KEYS = {"key.pocketphone.answer", "key.pocketphone.hangup", "key.pocketphone.mute", "key.pocketphone.record"};
	private static final com.dynacrown.pocketphone.phone.Key[] POCKET_DOES = {
			com.dynacrown.pocketphone.phone.Key.Y, com.dynacrown.pocketphone.phone.Key.U,
			com.dynacrown.pocketphone.phone.Key.M, com.dynacrown.pocketphone.phone.Key.J};
	private static final KeyMapping[] pocketKeys = new KeyMapping[POCKET_KEYS.length];
	private static final boolean[] pocketFresh = {true, true, true, true};
	private static String pocketLast = "none";
	/** Ticks until the camera's picture is taken, and until the phone comes back after it; -1 when neither is due. */
	private static int shotIn = -1, reopenIn = -1;
	private static boolean told;

	@Override
	public void onInitializeClient() {
		PocketPhone.openOnClient = PocketPhoneClient::rightClick;
		// A server that runs plugins cannot have the mod's item. Dyna's Core hands out a piece of paper there
		// that is told to look like the phone: a right click with it opens the phone as the real one does.
		try {
			net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) -> {
				if (!level.isClientSide() || !dressedPhone(player.getItemInHand(hand))) return net.minecraft.world.InteractionResult.PASS;
				try {
					rightClick();
				} catch (Throwable t) {
					PocketPhone.LOGGER.error("The phone could not be opened", t);
				}
				return net.minecraft.world.InteractionResult.SUCCESS;
			});
		} catch (RuntimeException | LinkageError e) {
			PocketPhone.LOGGER.warn("The phone of a plugin server only opens with its key: {}", e.toString());
		}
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
		try {
			// S: a video call that runs in the pocket comes up as large as the window, and inside the
			// phone S makes a call or a game large and small again. The game's own S, walking backwards,
			// stays what it is: the game lets two things share a key.
			int s = McKeys.number("KEY_S");
			if (s == Integer.MIN_VALUE) s = -1;
			fillKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(FILL_KEY, s, KeyMapping.Category.MISC));
		} catch (RuntimeException e) {
			PocketPhone.LOGGER.warn("The phone gets no key for the large picture: {}", e.toString());
		}
		for (int i = 0; i < POCKET_KEYS.length; i++) {
			try {
				int n = McKeys.number("KEY_" + POCKET_DOES[i].name());
				if (n == Integer.MIN_VALUE) n = -1;
				pocketKeys[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping(POCKET_KEYS[i], n, KeyMapping.Category.MISC));
			} catch (RuntimeException e) {
				PocketPhone.LOGGER.warn("The phone gets no key {}: {}", POCKET_KEYS[i], e.toString());
			}
		}
		PocketHud.register();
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

	/** Whether this is the phone a plugin server hands out: not the mod's own item, but something that is told to look like it. */
	static boolean dressedPhone(net.minecraft.world.item.ItemStack stack) {
		try {
			return stack != null && !stack.isEmpty() && stack.getItem() != PocketPhone.PHONE
					&& PocketPhone.id("phone").equals(stack.get(net.minecraft.core.component.DataComponents.ITEM_MODEL));
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** Whether the server had the phones' side when it was last looked at. */
	private static boolean signal;

	/** A world was entered: a phone for it. */
	private static void entered(Minecraft mc) {
		left();
		try {
			host = new McHost(mc);
			phone = new Phone(host);
			phone.connected();
			signal = serverHasMod();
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
		pretend = null;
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
			// A server that runs plugins says a moment after the world is entered that it has the phones'
			// side (Dyna's Core): the phone signs on then, as it does at once on a server with the mod.
			boolean now = serverHasMod();
			if (now && !signal) phone.connected();
			signal = now;
			if (openKey != null) {
				while (openKey.consumeClick()) open();
			}
			if (fillKey != null) fillKeyTick();
			pocketKeysTick();
			if (pretend != null) pretendFilms();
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

	/**
	 * S with the phone in the pocket. With a video call on, the phone comes out with the call as
	 * large as the window; otherwise the press is counted and thrown away, S is for walking then.
	 *
	 * <p>Only a fresh press does it. A key that is held sends presses over and over: one that was
	 * held before the call began (walking backwards), or is still held after it put the phone back,
	 * must not bring the phone out again and again.
	 */
	private static void fillKeyTick() {
		boolean pressed = false;
		while (fillKey.consumeClick()) pressed = true;
		if (fillQuiet > 0) {
			// Just put away: as long as presses keep coming, the key has not been let go.
			fillQuiet = pressed ? FILL_QUIET_TICKS : fillQuiet - 1;
			fillFresh = false;
			return;
		}
		if (pressed) {
			boolean act = fillFresh && screen == null && phone.callInPocket();
			fillFresh = false;
			if (act) {
				boolean held = fillKey.isDown();
				open();
				if (screen != null) {
					phone.fillFromPocket();
					screen.fillKeyHeld(held);
				}
			}
		}
		if (screen == null && !fillKey.isDown()) fillFresh = true;
	}

	/**
	 * Y, U, M and J with the phone in the pocket: a call is answered, ended and muted and the voice
	 * recorder started and stopped without taking the phone out, so the player keeps walking. With
	 * the phone out, or a chest or the chat open, the game does not count these presses at all.
	 * A key that is held is one press.
	 */
	private static void pocketKeysTick() {
		for (int i = 0; i < pocketKeys.length; i++) {
			KeyMapping key = pocketKeys[i];
			if (key == null) continue;
			boolean pressed = false;
			while (key.consumeClick()) pressed = true;
			if (pressed) {
				boolean act = pocketFresh[i] && screen == null && Mc.screen(Minecraft.getInstance()) == null;
				pocketFresh[i] = false;
				if (act) {
					boolean did = phone.pocketKey(POCKET_DOES[i]);
					pocketLast = POCKET_DOES[i] + (did ? " done" : " nothing to do");
				}
			}
			if (!key.isDown()) pocketFresh[i] = true;
		}
	}

	/** With the phone out: which of the pocket's keys this is, as the game's controls have them now. Null for none. */
	static com.dynacrown.pocketphone.phone.Key pocketKeyOf(net.minecraft.client.input.KeyEvent e) {
		try {
			for (int i = 0; i < pocketKeys.length; i++) {
				if (pocketKeys[i] != null && pocketKeys[i].matches(e)) return POCKET_DOES[i];
			}
		} catch (RuntimeException ex) {
			// Then it is no such key.
		}
		return null;
	}

	/** What is written on one of the pocket's keys: its letter, or what the player has put in its place. */
	static String pocketKeyName(com.dynacrown.pocketphone.phone.Key does) {
		try {
			for (int i = 0; i < pocketKeys.length; i++) {
				if (POCKET_DOES[i] != does) continue;
				if (pocketKeys[i] == null || pocketKeys[i].isUnbound()) break;
				String name = pocketKeys[i].getTranslatedKeyMessage().getString();
				if (name != null && !name.isBlank() && name.length() <= 12) return name.toUpperCase(java.util.Locale.ROOT);
			}
		} catch (RuntimeException e) {
			// The letter it comes with.
		}
		return does.name();
	}

	private static final int FILL_QUIET_TICKS = 6;
	private static boolean fillFresh = true;
	private static int fillQuiet;

	/** Whether this key is the one for the large picture, as the game's controls have it now. */
	static boolean isFillKey(net.minecraft.client.input.KeyEvent e) {
		try {
			return fillKey != null && fillKey.matches(e);
		} catch (RuntimeException ex) {
			return false;
		}
	}

	/** What is written on the key for the large picture: "S", or what the player has put in its place. */
	static String fillKeyName() {
		try {
			if (fillKey == null || fillKey.isUnbound()) return "S";
			String name = fillKey.getTranslatedKeyMessage().getString();
			return name == null || name.isBlank() || name.length() > 12 ? "S" : name.toUpperCase(java.util.Locale.ROOT);
		} catch (RuntimeException e) {
			return "S";
		}
	}

	static Phone phone() {
		return phone;
	}

	static boolean screenShown() {
		return screen != null;
	}

	/** The pretended other side of a call films: a sky, a hill and a sun that wanders, twenty times a second. */
	private static void pretendFilms() {
		if (phone == null || phone.calls.state() != com.dynacrown.pocketphone.phone.Calls.State.ACTIVE) {
			pretend = null;
			return;
		}
		int w = Protocol.CALL_W, h = Protocol.CALL_H, t = pretendTicks++;
		int[] px = new int[w * h];
		int sunX = 40 + t * 3 % (w - 80), sunY = 90;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int hill = h * 62 / 100 + (int) (18 * Math.sin((x + t) / 37.0));
				int c;
				if (y > hill) c = ((x / 28 + y / 28) & 1) == 0 ? 0xFF4E9A3C : 0xFF458A35;
				else c = 0xFF000000 | (90 + y / 6) << 16 | (150 + y / 8) << 8 | 235;
				int dx = x - sunX, dy = y - sunY;
				if (dx * dx + dy * dy < 26 * 26) c = 0xFFFFE27A;
				px[y * w + x] = c;
			}
		}
		for (String packet : pretend.picture(px)) phone.onPacket(packet);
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
			case "video call" -> {
				// Somebody rings with video and the call is taken: all of it only in this phone.
				String who = "00000000-0000-0000-0000-00000000c0de";
				phone.onPacket(com.dynacrown.pocketphone.core.Json.write(com.dynacrown.pocketphone.core.Json.map(
						"t", Protocol.CALL_RING, "from", who, "name", "Alex", "video", true)));
				phone.onPacket(com.dynacrown.pocketphone.core.Json.write(com.dynacrown.pocketphone.core.Json.map(
						"t", Protocol.CALL_ON, "peer", who, "name", "Alex", "video", true)));
				pretend = new com.dynacrown.pocketphone.phone.Calls.Sender();
				pretendTicks = 0;
				return phone.calls.state() + (phone.calls.video() ? " video" : " voice");
			}
			case "video call end" -> {
				phone.onPacket(com.dynacrown.pocketphone.core.Json.write(com.dynacrown.pocketphone.core.Json.map("t", Protocol.CALL_END)));
				pretend = null;
				return String.valueOf(phone.calls.state());
			}
			case "call" -> {
				return phone.calls.state() + ", " + phone.calls.framesGot() + " pictures";
			}
			case "voice ring" -> {
				// Somebody rings, without video; nobody has answered yet.
				phone.onPacket(com.dynacrown.pocketphone.core.Json.write(com.dynacrown.pocketphone.core.Json.map(
						"t", Protocol.CALL_RING, "from", "00000000-0000-0000-0000-00000000c0de", "name", "Alex", "video", false)));
				return phone.calls.state() + (phone.calls.video() ? " video" : " voice");
			}
			case "voice on" -> {
				// What the server says once the call is answered. No server knows this pretended call.
				phone.onPacket(com.dynacrown.pocketphone.core.Json.write(com.dynacrown.pocketphone.core.Json.map(
						"t", Protocol.CALL_ON, "peer", "00000000-0000-0000-0000-00000000c0de", "name", "Alex", "video", false)));
				return String.valueOf(phone.calls.state());
			}
			case "pocket" -> {
				// What the pocket shows and what its keys did last.
				return (phone.pocketShows() ? "shows" : "empty") + ", " + phone.calls.state() + (phone.calls.muted() ? " muted" : "")
						+ (phone.recorder.recording() ? ", recording" : "") + ", last key " + pocketLast;
			}
			case "size" -> {
				return phone.filling() ? "large" : phone.callInPocket() ? "pocket" : phone.canFill() ? "small" : "none";
			}
			case "game" -> {
				phone.launch(new com.dynacrown.pocketphone.phone.apps.SnakeApp());
				return "asked";
			}
			case "pocket drawn" -> {
				return String.valueOf(PocketHud.drawn());
			}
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
			case "film" -> {
				// The camera: whether it films, with the voice or without, and how long it may.
				String who = (phone.admin() ? "admin" : "player") + ", up to " + phone.filmFrames();
				if (!(phone.current() instanceof com.dynacrown.pocketphone.phone.apps.CameraApp cam)) return "no camera; " + who;
				return (cam.recording() ? "filming " + cam.filmedMillis() + " ms" : "idle") + (cam.muted() ? ", muted" : ", with the voice")
						+ ", microphone " + (cam.hasMic() ? "on" : cam.noMic() ? "none" : "off") + "; " + who;
			}
			case "shutter" -> {
				if (!(phone.current() instanceof com.dynacrown.pocketphone.phone.apps.CameraApp cam)) return "no camera";
				cam.videoMode(true);
				cam.shutter();
				return cam.recording() ? "filming" : "stopped";
			}
			case "video sound" -> {
				// The newest video: its pictures, and how much sound is in it.
				java.util.List<String> clips = com.dynacrown.pocketphone.phone.Clip.list(com.dynacrown.pocketphone.phone.Clip.dir(host));
				if (clips.isEmpty()) return "no video";
				com.dynacrown.pocketphone.phone.Clip clip = com.dynacrown.pocketphone.phone.Clip.load(com.dynacrown.pocketphone.phone.Clip.dir(host), clips.get(0));
				if (clip == null) return "unreadable";
				return clip.frames.size() + " pictures, " + clip.millis() + " ms, " + (clip.hasSound() ? clip.sound.size() + " packets of sound" : "no sound");
			}
			case "tok up" -> {
				// The newest video goes to PocketTok, through the real server.
				java.util.List<String> clips = com.dynacrown.pocketphone.phone.Clip.list(com.dynacrown.pocketphone.phone.Clip.dir(host));
				if (clips.isEmpty()) return "no video";
				String why = phone.tok.upload(clips.get(0), "A long one");
				return why == null ? "sending" : why;
			}
			case "tok" -> {
				int longest = 0;
				for (com.dynacrown.pocketphone.phone.Tok.Video v : phone.tok.videos()) longest = Math.max(longest, v.frames);
				return phone.tok.uploading() + (phone.tok.uploadNote().isEmpty() ? "" : " (" + phone.tok.uploadNote() + ")") + ", " + phone.tok.videos().size() + " videos, the longest " + longest + " pictures";
			}
			case "signal" -> {
				// Whether the server has the phones' side, and whether the phone is signed in to its cloud.
				return (serverHasMod() ? "signal" : "no signal") + ", cloud " + phone.cloud.state() + (phone.admin() ? ", admin" : "");
			}
			case "phone item" -> {
				// What the player holds and carries, as far as phones go.
				Minecraft mc = Minecraft.getInstance();
				if (mc.player == null) return "no player";
				int own = 0, dressed = 0;
				for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
					net.minecraft.world.item.ItemStack s = mc.player.getInventory().getItem(i);
					if (s.getItem() == PocketPhone.PHONE) own++;
					else if (dressedPhone(s)) dressed++;
				}
				net.minecraft.world.item.ItemStack held = mc.player.getMainHandItem();
				return own + " of the mod, " + dressed + " dressed, holding " + (held.getItem() == PocketPhone.PHONE ? "the mod's" : dressedPhone(held) ? "a dressed one" : "none");
			}
			case "hold phone" -> {
				// The slot of the hotbar that has a phone, or -1.
				Minecraft mc = Minecraft.getInstance();
				if (mc.player == null) return "-1";
				for (int i = 0; i < 9; i++) {
					net.minecraft.world.item.ItemStack s = mc.player.getInventory().getItem(i);
					if (s.getItem() == PocketPhone.PHONE || dressedPhone(s)) return String.valueOf(i);
				}
				return "-1";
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

	/** For the test in the game: what the key for the large picture is waiting for. */
	public static String fillKeyState() {
		return (fillFresh ? "fresh" : "held") + (fillQuiet > 0 ? ", quiet " + fillQuiet : "");
	}

	/** The phone's screen is no longer shown, whoever took it away. */
	static void screenGone(PhoneScreen which) {
		if (which == null || which != screen) return;
		screen = null;
		fillQuiet = FILL_QUIET_TICKS;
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
