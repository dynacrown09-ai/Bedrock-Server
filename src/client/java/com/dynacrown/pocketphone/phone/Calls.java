package com.dynacrown.pocketphone.phone;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import com.dynacrown.pocketphone.core.Jpg;
import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * Calls, voice or video, with one other player at a time. The server rings the other phone and
 * passes things on; this class keeps what the phone knows about the call, films the pictures of
 * a video call and unpacks the ones that arrive, and keeps the list of past calls.
 *
 * <p>A picture is {@link Protocol#CALL_W} by {@link Protocol#CALL_H} pixels: twice as wide and
 * twice as high as the phone's screen counts, so that it is still sharp where the screen is shown
 * large. It travels as a JPEG ({@link Jpg}), in base64, cut into at most
 * {@link Protocol#CALL_BANDS} packets. Every picture is whole in itself, so one that loses a
 * packet on the way is simply left out and the next one shows again. How hard the pictures are
 * squeezed follows the line: see {@link Sender}.
 *
 * <p>Sound: see {@link Voice}.
 */
public final class Calls {
	public enum State { IDLE, CALLING, RINGING, ACTIVE, OVER }

	/** A past call. */
	public static final class Entry {
		public String peer;
		public String name;
		public boolean video;
		/** "out", "in" or "missed". */
		public String kind;
		public long at;
		public int seconds;
	}

	public static final int W = Protocol.CALL_W, H = Protocol.CALL_H;
	/** The largest picture a phone unpacks: four times the screen's own count each way. */
	public static final int MAX_W = Phone.W * 4, MAX_H = Phone.H * 4;
	/** Packets one picture may take. */
	public static final int PARTS = Protocol.CALL_BANDS;
	private static final int LOG_MAX = 40;
	/** Ticks the last screen of a call stays up. */
	private static final int OVER_TICKS = 36;

	private final Phone phone;
	private final Host host;
	private final List<Entry> log = new ArrayList<>();
	/** Told about a call that was not answered: the name of who called. */
	Consumer<String> onMissed = n -> {
	};

	private State state = State.IDLE;
	private String peer = "", peerName = "";
	private boolean video;
	private boolean incoming;
	private int ticks;
	private int talked;
	private String note = "";
	private boolean muted, camOn = true, selfie = true;
	private boolean peerCam = true, peerMuted;
	private int[] myView, peerView;
	private final Sender sender = new Sender();
	private final Receiver receiver = new Receiver();
	private final Voice voice;
	private int peerW = W, peerH = H;
	private int framesGot;
	private int budgetFrom, budgetChars;
	private int unseen;
	private boolean loaded;

	Calls(Phone phone) {
		this.phone = phone;
		this.host = phone.host;
		this.voice = new Voice(host);
	}

	// ---------------------------------------------------------------- what the screens ask

	public State state() {
		return state;
	}

	/** True while there is a call to show: ringing, talking, or just over. */
	public boolean showing() {
		return state != State.IDLE;
	}

	public String peer() {
		return peer;
	}

	public String peerName() {
		return peerName;
	}

	public boolean video() {
		return video;
	}

	/** Seconds talked in the call that is on, or was on last. */
	public int seconds() {
		return talked / 20;
	}

	public String note() {
		return note;
	}

	public boolean muted() {
		return muted;
	}

	public boolean camOn() {
		return camOn;
	}

	public boolean selfie() {
		return selfie;
	}

	public boolean peerCam() {
		return peerCam;
	}

	public boolean peerMuted() {
		return peerMuted;
	}

	/** Our own picture as it was last sent; null when the camera is off. */
	public int[] myView() {
		return myView;
	}

	/** The newest picture from the other side; null before the first whole one. */
	public int[] peerView() {
		return peerView;
	}

	/** How wide and how high {@link #peerView()} is: the other phone decides that. */
	public int peerW() {
		return peerW;
	}

	public int peerH() {
		return peerH;
	}

	/** The sound of the call: how loud each side is, and whether there is a microphone. */
	public Voice voice() {
		return voice;
	}

	/** How many pictures have arrived in this call. */
	public int framesGot() {
		return framesGot;
	}

	/** Past calls, newest first. */
	public List<Entry> log() {
		load();
		return log;
	}

	/** Missed calls nobody has looked at yet. */
	public int unseen() {
		return unseen;
	}

	public void seen() {
		unseen = 0;
	}

	public void clearLog() {
		load();
		log.clear();
		save();
	}

	// ---------------------------------------------------------------- what the player does

	/** Rings another player. Null when it is on its way, else why not. */
	public String start(String id, String name, boolean withVideo) {
		if (id == null || id.isEmpty() || id.equals(host.playerId())) return "Nobody to call";
		if (state != State.IDLE && state != State.OVER) return "Already in a call";
		if (!host.serverHasMod()) return "No signal";
		clear();
		state = State.CALLING;
		peer = id;
		peerName = name == null || name.isEmpty() ? "Player" : name;
		video = withVideo;
		incoming = false;
		ticks = 0;
		host.send(Json.write(Json.map("t", Protocol.CALL_START, "to", id, "video", withVideo)));
		return null;
	}

	public void accept() {
		if (state != State.RINGING) return;
		host.send(Json.write(Json.map("t", Protocol.CALL_ACCEPT)));
	}

	public void decline() {
		if (state != State.RINGING) return;
		host.send(Json.write(Json.map("t", Protocol.CALL_DECLINE)));
		record("in", 0);
		over("Declined");
	}

	/** Ends the call, or stops ringing the other player. */
	public void hangUp() {
		if (state == State.RINGING) {
			decline();
			return;
		}
		if (state != State.CALLING && state != State.ACTIVE) return;
		host.send(Json.write(Json.map("t", Protocol.CALL_END)));
		boolean was = state == State.ACTIVE;
		record(incoming ? "in" : "out", was ? seconds() : 0);
		over(was ? "Call ended" : "Cancelled");
	}

	public void toggleMute() {
		if (state != State.ACTIVE) return;
		muted = !muted;
		host.voice(peer, muted);
		tell();
	}

	public void toggleCam() {
		if (state != State.ACTIVE || !video) return;
		camOn = !camOn;
		if (!camOn) myView = null;
		sender.reset();
		tell();
	}

	/** Front camera or back camera. */
	public void flip() {
		if (state != State.ACTIVE || !video) return;
		selfie = !selfie;
		sender.reset();
	}

	private void tell() {
		host.send(Json.write(Json.map("t", Protocol.CALL_SET, "cam", camOn, "mute", muted)));
	}

	// ---------------------------------------------------------------- the server speaks

	void apply(Map<String, Object> p) {
		switch (Json.str(p.get("t"), "")) {
			case Protocol.CALL_OUT -> {
				if (state == State.CALLING) peerName = Json.str(p.get("name"), peerName);
			}
			case Protocol.CALL_RING -> {
				String from = Json.str(p.get("from"), "");
				if (from.isEmpty() || state != State.IDLE && state != State.OVER) return;
				clear();
				state = State.RINGING;
				peer = from;
				peerName = com.dynacrown.pocketphone.core.MessageBook.clean(Json.str(p.get("name"), "Player"), 32, false);
				video = Json.bool(p.get("video"), false);
				incoming = true;
				ticks = 0;
				phone.sound(Host.Sound.RING);
				if (!phone.visible()) phone.notify("Phone", peerName + " is calling", null);
			}
			case Protocol.CALL_ON -> {
				if (state != State.CALLING && state != State.RINGING) return;
				if (!peer.equals(Json.str(p.get("peer"), ""))) return;
				state = State.ACTIVE;
				ticks = 0;
				talked = 0;
				muted = false;
				camOn = true;
				selfie = true;
				peerCam = true;
				peerMuted = false;
				host.voice(peer, false);
				voice.start();
			}
			case Protocol.CALL_PEER -> {
				if (state != State.ACTIVE) return;
				peerCam = Json.bool(p.get("cam"), true);
				peerMuted = Json.bool(p.get("mute"), false);
				if (!peerCam) forgetPicture();
			}
			case Protocol.CALL_FRAME -> {
				if (state == State.ACTIVE && video) picture(p);
			}
			case Protocol.CALL_VOICE -> {
				if (state == State.ACTIVE) voice.got(p);
			}
			case Protocol.CALL_END -> ended(Json.str(p.get("why"), "ended"));
			default -> {
			}
		}
	}

	private void ended(String why) {
		switch (state) {
			case CALLING -> {
				record("out", 0);
				over(switch (why) {
					case "declined" -> "Declined";
					case "busy" -> "Busy";
					case "offline" -> "Not online";
					case "noanswer" -> "No answer";
					case "left" -> "Left the game";
					default -> "Call ended";
				});
			}
			case RINGING -> {
				record("missed", 0);
				unseen++;
				over("Missed call");
				onMissed.accept(peerName);
			}
			case ACTIVE -> {
				record(incoming ? "in" : "out", seconds());
				over(why.equals("left") ? "Left the game" : "Call ended");
			}
			default -> {
			}
		}
	}

	/** After joining a server: no call survives that. */
	void reset() {
		if (state == State.ACTIVE) record(incoming ? "in" : "out", seconds());
		if (state != State.IDLE) host.voice(null, false);
		voice.stop();
		clear();
		state = State.IDLE;
	}

	private void clear() {
		note = "";
		myView = null;
		sender.reset();
		forgetPicture();
		framesGot = 0;
		budgetChars = 0;
		talked = 0;
		muted = false;
		camOn = true;
		selfie = true;
		peerCam = true;
		peerMuted = false;
	}

	private void over(String text) {
		if (state == State.ACTIVE) host.voice(null, false);
		voice.stop();
		state = State.OVER;
		note = text;
		ticks = 0;
		myView = null;
		sender.reset();
		forgetPicture();
	}

	private void forgetPicture() {
		peerView = null;
		receiver.reset();
	}

	// ---------------------------------------------------------------- every tick

	void tick() {
		if (state == State.IDLE) return;
		ticks++;
		switch (state) {
			case CALLING -> {
				if (ticks % 60 == 1) phone.sound(Host.Sound.DIAL);
				if (ticks * 50L > Protocol.CALL_RING_MS) {
					host.send(Json.write(Json.map("t", Protocol.CALL_END)));
					record("out", 0);
					over("No answer");
				}
			}
			case RINGING -> {
				if (ticks % 40 == 0) phone.sound(Host.Sound.RING);
			}
			case ACTIVE -> {
				talked++;
				voice.tick(muted);
				if (video && camOn) film();
			}
			case OVER -> {
				if (ticks > OVER_TICKS) state = State.IDLE;
			}
			default -> {
			}
		}
	}

	private void film() {
		// Too much sent in this second: film less often rather than swamp the line.
		if (ticks - budgetFrom >= 20 || ticks < budgetFrom) {
			budgetFrom = ticks;
			budgetChars = 0;
		}
		if (budgetChars > Protocol.CALL_BUDGET_CHARS) return;
		int[] px = host.viewPixels(W, H, selfie);
		if (px == null || px.length < W * H) return;
		myView = px;
		for (String packet : sender.picture(px)) {
			budgetChars += packet.length();
			host.send(packet);
		}
	}

	/**
	 * Turns pictures into the packets that carry them. One for each side of a call.
	 *
	 * <p>It aims at a number of characters for a picture, which is what the line allows in a second
	 * divided by the pictures filmed in it. A picture that came out larger makes the next ones
	 * rougher, a smaller one makes them finer again: a view full of leaves and a wall of stone both
	 * arrive at the pace the camera films.
	 */
	public static final class Sender {
		public static final float ROUGHEST = 0.25f, FINEST = 0.82f;
		private final String type;
		private final int aim;
		private float quality = 0.6f;
		private long n, c;

		public Sender() {
			this(Protocol.CALL_FRAME, Protocol.CALL_BUDGET_CHARS / Protocol.CALL_FPS);
		}

		/** For pictures that travel under another name than those of a call, as the ones of a live stream do. */
		public Sender(String type) {
			this(type, Protocol.CALL_BUDGET_CHARS / Protocol.CALL_FPS);
		}

		/** {@code aim}: how many characters a picture should take. */
		public Sender(String type, int aim) {
			this.type = type;
			this.aim = Math.max(2000, aim);
		}

		/** Every picture is whole in itself; there is nothing to begin again. Kept for those who ask after a gap. */
		public void reset() {
		}

		/** How hard the pictures are squeezed just now: {@link #ROUGHEST} to {@link #FINEST}. */
		public float quality() {
			return quality;
		}

		/** The packets for one picture of {@link Calls#W} by {@link Calls#H}. */
		public List<String> picture(int[] px) {
			return picture(px, W, H);
		}

		/** The packets for one picture; none when it cannot be packed small enough to travel. */
		public List<String> picture(int[] px, int w, int h) {
			List<String> out = new ArrayList<>();
			byte[] jpg = Jpg.encode(px, w, h, quality);
			if (jpg == null) return out;
			String d = Base64.getEncoder().encodeToString(jpg);
			int len = d.length();
			if (len > aim * 6 / 5) quality = Math.max(ROUGHEST, quality - (len > aim * 2 ? 0.12f : 0.05f));
			else if (len < aim * 3 / 4) quality = Math.min(FINEST, quality + 0.02f);
			// Too large for the packets a picture may take: left out, and the next one is rougher.
			if (len > Protocol.CALL_FRAME_CHARS * PARTS) return out;
			n++;
			int parts = (len + Protocol.CALL_FRAME_CHARS - 1) / Protocol.CALL_FRAME_CHARS;
			for (int b = 0; b < parts; b++) {
				String part = d.substring(b * Protocol.CALL_FRAME_CHARS, Math.min(len, (b + 1) * Protocol.CALL_FRAME_CHARS));
				out.add(Json.write(Json.map("t", type, "d", part, "k", b == parts - 1, "n", n, "b", b, "c", ++c)));
			}
			return out;
		}
	}

	/** Puts the packets of a {@link Sender} together again into pictures. */
	public static final class Receiver {
		private final StringBuilder got = new StringBuilder();
		private long gotN, gotC;
		private int next;
		private boolean whole;
		private int[] view;
		private int w, h;
		private int frames;

		public Receiver() {
			reset();
		}

		/** Nothing received counts any more. */
		public void reset() {
			got.setLength(0);
			gotN = 0;
			gotC = 0;
			next = 0;
			whole = false;
			frames = 0;
			view = null;
			w = 0;
			h = 0;
		}

		/** The newest picture; null until one has arrived whole. A new picture is a new array. */
		public int[] view() {
			return view;
		}

		public int w() {
			return w;
		}

		public int h() {
			return h;
		}

		/** Pictures received since the last {@link #reset}. */
		public int frames() {
			return frames;
		}

		/** Takes one packet. True when it completed a picture. */
		public boolean take(Map<String, Object> p) {
			String d = Json.str(p.get("d"), "");
			int b = (int) Json.num(p.get("b"), -1);
			if (b < 0 || b >= PARTS || d.isEmpty() || d.length() > Protocol.CALL_FRAME_CHARS) return false;
			boolean last = Json.bool(p.get("k"), false);
			long n = Json.num(p.get("n"), 0), count = Json.num(p.get("c"), 0);
			boolean inTurn = count == gotC + 1;
			gotC = count;
			if (b == 0) {
				// A picture begins: whatever was left of the one before is dropped.
				got.setLength(0);
				gotN = n;
				next = 0;
				whole = true;
			} else if (!inTurn || n != gotN || b != next) {
				// A packet was lost on the way: this picture is left out.
				whole = false;
			}
			if (!whole) return false;
			got.append(d);
			next++;
			if (!last) return false;
			whole = false;
			byte[] jpg;
			try {
				jpg = Base64.getDecoder().decode(got.toString());
			} catch (IllegalArgumentException e) {
				return false;
			} finally {
				got.setLength(0);
			}
			Jpg.Pic pic = Jpg.decode(jpg, MAX_W, MAX_H);
			if (pic == null) return false;
			view = pic.px();
			w = pic.w();
			h = pic.h();
			frames++;
			return true;
		}
	}

	private void picture(Map<String, Object> p) {
		if (!receiver.take(p)) return;
		framesGot++;
		peerView = receiver.view();
		peerW = receiver.w();
		peerH = receiver.h();
	}

	// ---------------------------------------------------------------- the list of past calls

	private void record(String kind, int seconds) {
		load();
		Entry e = new Entry();
		e.peer = peer;
		e.name = peerName;
		e.video = video;
		e.kind = kind;
		e.at = host.nowMillis();
		e.seconds = seconds;
		log.add(0, e);
		while (log.size() > LOG_MAX) log.remove(log.size() - 1);
		save();
	}

	private Path file() {
		Path dir = host.dataDir();
		return dir == null ? null : dir.resolve("calls.json");
	}

	private void load() {
		if (loaded) return;
		loaded = true;
		Path f = file();
		if (f == null || !Files.isRegularFile(f)) return;
		try {
			for (Object o : Json.list(Json.readObject(Files.readString(f, StandardCharsets.UTF_8)).get("calls"))) {
				Map<String, Object> m = Json.obj(o);
				Entry e = new Entry();
				e.peer = Json.str(m.get("peer"), "");
				e.name = com.dynacrown.pocketphone.core.MessageBook.clean(Json.str(m.get("name"), "Player"), 32, false);
				e.video = Json.bool(m.get("video"), false);
				String kind = Json.str(m.get("kind"), "out");
				e.kind = kind.equals("in") || kind.equals("missed") ? kind : "out";
				e.at = Json.num(m.get("at"), 0);
				e.seconds = (int) Math.max(0, Math.min(86_400, Json.num(m.get("s"), 0)));
				if (!e.peer.isEmpty() && log.size() < LOG_MAX) log.add(e);
			}
		} catch (IOException | RuntimeException e) {
			// A list of calls that cannot be read is not worth stopping the phone for.
			log.clear();
		}
	}

	private void save() {
		Path f = file();
		if (f == null) return;
		List<Object> all = new ArrayList<>();
		for (Entry e : log) {
			all.add(Json.map("peer", e.peer, "name", e.name, "video", e.video, "kind", e.kind, "at", e.at, "s", e.seconds));
		}
		try {
			Files.createDirectories(f.getParent());
			Path tmp = f.resolveSibling("calls.json.tmp");
			Files.writeString(tmp, Json.write(Json.map("calls", all)), StandardCharsets.UTF_8);
			Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			// Kept in memory; tried again after the next call.
		}
	}
}
