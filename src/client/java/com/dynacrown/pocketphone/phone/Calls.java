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
 * (5 bits red, 6 green, 5 blue), compressed, in base64. Most pictures are sent as the difference
 * from the one before, so a view that stands still costs next to nothing; every twentieth is
 * whole, and a phone that missed one waits for the next whole one.
 *
 * <p>Sound: the phone tells the game who it is talking to ({@link Host#voice}); carrying the
 * voices is the game's job.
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
	private byte[] sentRaw, gotRaw;
	private long sentN, gotN;
	private int unseen;
	private boolean loaded;

	Calls(Phone phone) {
		this.phone = phone;
		this.host = phone.host;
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

	/** The newest picture from the other side; null before the first. */
	public int[] peerView() {
		return peerView;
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
		sentRaw = null;
		tell();
	}

	/** Front camera or back camera. */
	public void flip() {
		if (state != State.ACTIVE || !video) return;
		selfie = !selfie;
		sentRaw = null;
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
			}
			case Protocol.CALL_PEER -> {
				if (state != State.ACTIVE) return;
				peerCam = Json.bool(p.get("cam"), true);
				peerMuted = Json.bool(p.get("mute"), false);
				if (!peerCam) {
					peerView = null;
					gotRaw = null;
				}
			}
			case Protocol.CALL_FRAME -> {
				if (state == State.ACTIVE && video) picture(p);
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
		clear();
		state = State.IDLE;
	}

	private void clear() {
		note = "";
		myView = null;
		peerView = null;
		sentRaw = null;
		gotRaw = null;
		sentN = 0;
		gotN = 0;
		talked = 0;
		muted = false;
		camOn = true;
		selfie = true;
		peerCam = true;
		peerMuted = false;
	}

	private void over(String text) {
		if (state == State.ACTIVE) host.voice(null, false);
		state = State.OVER;
		note = text;
		ticks = 0;
		myView = null;
		peerView = null;
		sentRaw = null;
		gotRaw = null;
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
		int[] px = host.viewPixels(W, H, selfie);
		if (px == null || px.length < W * H) return;
		myView = px;
		byte[] now = raw(px);
		boolean key = sentRaw == null || sentN % KEY_EVERY == 0;
		String d = pack(now, key ? null : sentRaw);
		if (d.length() > Protocol.CALL_FRAME_CHARS) {
			// Too busy a picture to fit: fewer colours, and whole, so the other side is not left guessing.
			for (int i = 0; i < now.length; i += 2) {
				now[i] &= (byte) 0xE7;
				now[i + 1] &= 0x1C;
			}
			key = true;
			d = pack(now, null);
			if (d.length() > Protocol.CALL_FRAME_CHARS) {
				sentRaw = null;
				return;
			}
		}
		sentRaw = now;
		host.send(Json.write(Json.map("t", Protocol.CALL_FRAME, "d", d, "k", key, "n", ++sentN)));
	}

	private void picture(Map<String, Object> p) {
		String d = Json.str(p.get("d"), "");
		if (d.isEmpty() || d.length() > Protocol.CALL_FRAME_CHARS) return;
		boolean key = Json.bool(p.get("k"), false);
		long n = Json.num(p.get("n"), 0);
		if (!key && (gotRaw == null || n != gotN + 1)) {
			// One was lost on the way: differences mean nothing until the next whole picture.
			gotRaw = null;
			return;
		}
		byte[] body = unpack(d);
		if (body == null) {
			gotRaw = null;
			return;
		}
		if (!key) {
			for (int i = 0; i < body.length; i++) body[i] ^= gotRaw[i];
		}
		gotRaw = body;
		gotN = n;
		int[] px = new int[W * H];
		for (int i = 0; i < px.length; i++) {
			int v = (body[i * 2] & 255) << 8 | body[i * 2 + 1] & 255;
			int r = v >> 11 & 31, g = v >> 5 & 63, b = v & 31;
			px[i] = 0xFF000000 | (r << 3 | r >> 2) << 16 | (g << 2 | g >> 4) << 8 | b << 3 | b >> 2;
		}
		peerView = px;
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

	/** Compresses a picture, as it is or as its difference from {@code before}. */
	public static String pack(byte[] now, byte[] before) {
		byte[] body = now;
		if (before != null) {
			body = new byte[now.length];
			for (int i = 0; i < now.length; i++) body[i] = (byte) (now[i] ^ before[i]);
		}
		Deflater def = new Deflater(Deflater.BEST_SPEED);
		try {
			def.setInput(body);
			def.finish();
			byte[] buf = new byte[body.length + 64];
			int n = 0;
			while (!def.finished() && n < buf.length) n += def.deflate(buf, n, buf.length - n);
			// Did not fit even this buffer: say so with something no limit lets through.
			if (!def.finished()) return "x".repeat(Protocol.CALL_FRAME_CHARS + 1);
			return Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(buf, n));
		} finally {
			def.end();
		}
	}

	/** The bytes of one picture, or null when the text is not exactly that. */
	public static byte[] unpack(String d) {
		byte[] in;
		try {
			in = Base64.getDecoder().decode(d);
		} catch (IllegalArgumentException e) {
			return null;
		}
		byte[] out = new byte[W * H * 2];
		Inflater inf = new Inflater();
		try {
			inf.setInput(in);
			int n = 0;
			while (n < out.length) {
				int got = inf.inflate(out, n, out.length - n);
				if (got == 0) break;
				n += got;
			}
			// Exactly one picture: not less, and nothing after it.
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
