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
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * Calls, voice or video, with one other player at a time. The server rings the other phone and
 * passes things on; this class keeps what the phone knows about the call, films the pictures of
 * a video call and unpacks the ones that arrive, and keeps the list of past calls.
 *
 * <p>A picture is {@link Protocol#CALL_W} by {@link Protocol#CALL_H} pixels of two bytes each
 * (5 bits red, 6 green, 5 blue). It travels as {@link Protocol#CALL_BANDS} strips, each
 * compressed, in base64, in a packet of its own. Most strips are sent as the difference from
 * the same strip of the picture before, and not at all when nothing in them changed, so a view
 * that stands still costs next to nothing; once a second each strip goes whole, and a phone that
 * missed a packet leaves the strips alone until their next whole one.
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
	public static final int BANDS = Protocol.CALL_BANDS, BAND_BYTES = W * (H / BANDS) * 2;
	private static final int KEY_EVERY = 20;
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
	private final Voice voice;
	private final byte[] gotRaw = new byte[W * H * 2];
	private final int[] gotView = new int[W * H];
	/** Strips that are not to be trusted until they arrive whole: at first, all of them. */
	private final boolean[] stale = new boolean[BANDS];
	private int seen;
	private long gotN, gotC;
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
		seen = 0;
		gotN = 0;
		gotC = 0;
		java.util.Arrays.fill(stale, true);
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

	/** Turns pictures into the packets that carry them. One for each side of a call. */
	public static final class Sender {
		private final String type;
		private byte[] sent;
		private long n, c;

		public Sender() {
			this(Protocol.CALL_FRAME);
		}

		/** For pictures that travel under another name than those of a call, as the ones of a live stream do. */
		public Sender(String type) {
			this.type = type;
		}

		/** The next picture goes whole. */
		public void reset() {
			sent = null;
		}

		/** The packets for one picture: one for each strip that changed, or is due to go whole. */
		public List<String> picture(int[] px) {
			byte[] now = raw(px);
			List<String> out = new ArrayList<>();
			n++;
			for (int b = 0; b < BANDS; b++) {
				// Each strip goes whole once a second, the strips taking turns.
				boolean key = sent == null || (n + b * (KEY_EVERY / BANDS)) % KEY_EVERY == 0;
				int off = b * BAND_BYTES;
				if (!key && java.util.Arrays.equals(now, off, off + BAND_BYTES, sent, off, off + BAND_BYTES)) continue;
				String d = pack(now, key ? null : sent, off);
				if (d.length() > Protocol.CALL_FRAME_CHARS) {
					key = true;
					d = pack(now, null, off);
				}
				out.add(Json.write(Json.map("t", type, "d", d, "k", key, "n", n, "b", b, "c", ++c)));
			}
			sent = now;
			return out;
		}
	}

	/** Puts the packets of a {@link Sender} together again into pictures. */
	public static final class Receiver {
		private final byte[] raw = new byte[W * H * 2];
		private final int[] view = new int[W * H];
		private final boolean[] stale = new boolean[BANDS];
		private int seen;
		private long gotN, gotC;
		private int frames;

		public Receiver() {
			reset();
		}

		/** Nothing received counts any more: every strip has to come whole again. */
		public void reset() {
			seen = 0;
			gotN = 0;
			gotC = 0;
			frames = 0;
			java.util.Arrays.fill(stale, true);
		}

		/** The picture as far as it has arrived; null until every strip has been here once. */
		public int[] view() {
			return seen == (1 << BANDS) - 1 ? view : null;
		}

		/** Pictures received since the last {@link #reset}. */
		public int frames() {
			return frames;
		}

		/** Takes one packet. */
		public void take(Map<String, Object> p) {
			String d = Json.str(p.get("d"), "");
			int b = (int) Json.num(p.get("b"), -1);
			if (b < 0 || b >= BANDS || d.isEmpty() || d.length() > Protocol.CALL_FRAME_CHARS) return;
			boolean key = Json.bool(p.get("k"), false);
			long n = Json.num(p.get("n"), 0), count = Json.num(p.get("c"), 0);
			// A packet was lost on the way: differences mean nothing until a strip comes whole again.
			if (count != gotC + 1) java.util.Arrays.fill(stale, true);
			gotC = count;
			if (!key && stale[b]) return;
			byte[] body = unpack(d);
			if (body == null) {
				stale[b] = true;
				return;
			}
			int off = b * BAND_BYTES;
			if (key) {
				System.arraycopy(body, 0, raw, off, BAND_BYTES);
				seen |= 1 << b;
				stale[b] = false;
			} else {
				for (int i = 0; i < BAND_BYTES; i++) raw[off + i] ^= body[i];
			}
			for (int i = off / 2; i < (off + BAND_BYTES) / 2; i++) {
				int v = (raw[i * 2] & 255) << 8 | raw[i * 2 + 1] & 255;
				int r = v >> 11 & 31, g = v >> 5 & 63, bl = v & 31;
				view[i] = 0xFF000000 | (r << 3 | r >> 2) << 16 | (g << 2 | g >> 4) << 8 | bl << 3 | bl >> 2;
			}
			if (n != gotN) {
				gotN = n;
				frames++;
			}
		}
	}

	private void picture(Map<String, Object> p) {
		String d = Json.str(p.get("d"), "");
		int b = (int) Json.num(p.get("b"), -1);
		if (b < 0 || b >= BANDS || d.isEmpty() || d.length() > Protocol.CALL_FRAME_CHARS) return;
		boolean key = Json.bool(p.get("k"), false);
		long n = Json.num(p.get("n"), 0), count = Json.num(p.get("c"), 0);
		// A packet was lost on the way: differences mean nothing until a strip comes whole again.
		if (count != gotC + 1) java.util.Arrays.fill(stale, true);
		gotC = count;
		if (!key && stale[b]) return;
		byte[] body = unpack(d);
		if (body == null) {
			stale[b] = true;
			return;
		}
		int off = b * BAND_BYTES;
		if (key) {
			System.arraycopy(body, 0, gotRaw, off, BAND_BYTES);
			if (stale[b]) seen |= 1 << b;
			stale[b] = false;
		} else {
			for (int i = 0; i < BAND_BYTES; i++) gotRaw[off + i] ^= body[i];
		}
		for (int i = off / 2; i < (off + BAND_BYTES) / 2; i++) {
			int v = (gotRaw[i * 2] & 255) << 8 | gotRaw[i * 2 + 1] & 255;
			int r = v >> 11 & 31, g = v >> 5 & 63, bl = v & 31;
			gotView[i] = 0xFF000000 | (r << 3 | r >> 2) << 16 | (g << 2 | g >> 4) << 8 | bl << 3 | bl >> 2;
		}
		if (n != gotN) {
			gotN = n;
			framesGot++;
		}
		// Shown once every strip has been here.
		if (seen == (1 << BANDS) - 1) peerView = gotView;
	}

	/** The pixels as two bytes each. */
	public static byte[] raw(int[] px) {
		byte[] b = new byte[W * H * 2];
		for (int i = 0; i < W * H; i++) {
			int c = px[i];
			int v = (c >> 19 & 31) << 11 | (c >> 10 & 63) << 5 | c >> 3 & 31;
			b[i * 2] = (byte) (v >> 8);
			b[i * 2 + 1] = (byte) v;
		}
		return b;
	}

	/** Compresses the strip that starts at {@code off}, as it is or as its difference from {@code before}. */
	public static String pack(byte[] now, byte[] before, int off) {
		byte[] body = new byte[BAND_BYTES];
		for (int i = 0; i < BAND_BYTES; i++) body[i] = before == null ? now[off + i] : (byte) (now[off + i] ^ before[off + i]);
		Deflater def = new Deflater(Deflater.BEST_SPEED);
		try {
			def.setInput(body);
			def.finish();
			byte[] buf = new byte[body.length + 256];
			int n = 0;
			while (!def.finished() && n < buf.length) n += def.deflate(buf, n, buf.length - n);
			// Did not fit even this buffer: say so with something no limit lets through.
			if (!def.finished()) return "x".repeat(Protocol.CALL_FRAME_CHARS + 1);
			return Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(buf, n));
		} finally {
			def.end();
		}
	}

	/** The bytes of one strip, or null when the text is not exactly that. */
	public static byte[] unpack(String d) {
		byte[] in;
		try {
			in = Base64.getDecoder().decode(d);
		} catch (IllegalArgumentException e) {
			return null;
		}
		byte[] out = new byte[BAND_BYTES];
		Inflater inf = new Inflater();
		try {
			inf.setInput(in);
			int n = 0;
			while (n < out.length) {
				int got = inf.inflate(out, n, out.length - n);
				if (got == 0) break;
				n += got;
			}
			// Exactly one strip: not less, and nothing after it.
			if (n != out.length) return null;
			if (!inf.finished() && inf.inflate(new byte[1]) != 0) return null;
			return inf.finished() ? out : null;
		} catch (DataFormatException e) {
			return null;
		} finally {
			inf.end();
		}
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
