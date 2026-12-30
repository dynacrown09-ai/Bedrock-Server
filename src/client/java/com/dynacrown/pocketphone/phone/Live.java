package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * DynaStream on the phone. Going live sends what the phone's camera sees, what the microphone
 * hears and the music that plays to everybody who opens the stream; watching shows somebody
 * else's. A stream goes on with the phone in the pocket: the viewers then see what its maker sees.
 */
public final class Live {
	/** Somebody who is live. */
	public static final class Info {
		public String id = "", name = "", title = "";
		/** When it began, by this phone's clock. */
		public long since;
		public int viewers;
	}

	/** A line written under a stream. */
	public record Said(String from, String name, String text) {
	}

	/** Something worth a notification. */
	public record Note(String title, String body, String id) {
	}

	private static final int OPEN_AT = 260, HANG = 12;
	private static final int FRAME = Voice.FRAME;
	private static final int SAID_MAX = 30;

	private final Phone phone;
	private final Host host;
	private final List<Info> lives = new ArrayList<>();
	private final List<Said> said = new ArrayList<>();
	private boolean synced;
	private String note = "";

	// ---- our own stream
	private boolean live, starting;
	private String title = "";
	private long since;
	private int viewers;
	private long hearts;
	private boolean muted, selfie;
	private int[] myView;
	private final Calls.Sender sender = new Calls.Sender(Protocol.LIVE_FRAME, Protocol.LIVE_BUDGET_CHARS / Protocol.LIVE_FPS);
	private int ticks, budgetFrom, budgetChars;
	private boolean mic;
	private final short[] heard = new short[FRAME * 6];
	private int have;
	private final short[] tune = new short[FRAME * 8];
	private int tuneHave;
	private final short[] mix = new short[FRAME];
	private final int[] state = new int[2];
	private int open;
	private long voiceN, voiceSent, framesSent;
	private float myLevel;

	// ---- the stream we watch
	private String watchId = "", watchName = "", watchTitle = "";
	private boolean joined;
	private int watchViewers;
	private long watchSince;
	private final Calls.Receiver receiver = new Calls.Receiver();
	private float theirLevel;
	private long played;

	Live(Phone phone) {
		this.phone = phone;
		this.host = phone.host;
	}

	// ---------------------------------------------------------------- what the screens ask

	public List<Info> lives() {
		return lives;
	}

	public boolean synced() {
		return synced;
	}

	/** True while we are live. */
	public boolean live() {
		return live;
	}

	public boolean starting() {
		return starting;
	}

	public String title() {
		return title;
	}

	/** Seconds our stream has run. */
	public int seconds() {
		return live ? (int) Math.max(0, (host.nowMillis() - since) / 1000) : 0;
	}

	public int viewers() {
		return live ? viewers : watchViewers;
	}

	public long hearts() {
		return hearts;
	}

	public boolean muted() {
		return muted;
	}

	public boolean hasMic() {
		return mic;
	}

	public boolean selfie() {
		return selfie;
	}

	/** What our camera sent last; null before the first picture. */
	public int[] myView() {
		return myView;
	}

	public float myLevel() {
		return myLevel;
	}

	public float theirLevel() {
		return theirLevel;
	}

	/** The id of the stream we watch, or empty. */
	public String watching() {
		return watchId;
	}

	/** True once the server has let us into the stream we asked for. */
	public boolean joined() {
		return joined;
	}

	public String watchName() {
		return watchName;
	}

	public String watchTitle() {
		return watchTitle;
	}

	public int watchSeconds() {
		return joined ? (int) Math.max(0, (host.nowMillis() - watchSince) / 1000) : 0;
	}

	/** The picture of the stream we watch; null until one has arrived whole. */
	public int[] view() {
		return joined ? receiver.view() : null;
	}

	/** How wide and how high {@link #view()} is. */
	public int viewW() {
		return receiver.w();
	}

	public int viewH() {
		return receiver.h();
	}

	/** The lines written under the stream we are in, oldest first. */
	public List<Said> said() {
		return said;
	}

	/** Why the last stream ended or could not be started; empty when there is nothing to say. */
	public String note() {
		return note;
	}

	public void clearNote() {
		note = "";
	}

	/** For the checks: packets of sound and pictures sent while live, pictures received and samples played while watching. */
	public long voiceSent() {
		return voiceSent;
	}

	public long framesSent() {
		return framesSent;
	}

	public int framesGot() {
		return receiver.frames();
	}

	public long played() {
		return played;
	}

	// ---------------------------------------------------------------- what the screens do

	private void send(Object... kv) {
		host.send(Json.write(Json.map(kv)));
	}

	public void sync() {
		if (host.serverHasMod()) send("t", Protocol.LIVE_SYNC);
	}

	/** Goes live. Says why not when it cannot; null when the server has been asked. */
	public String start(String wanted) {
		if (live || starting) return null;
		if (!host.serverHasMod()) return "This server does not run the mod";
		if (phone.calls.showing()) return "Not during a call";
		if (phone.recorder.recording()) return "Stop the recording first";
		leave();
		note = "";
		starting = true;
		title = wanted == null ? "" : wanted.trim();
		send("t", Protocol.LIVE_START, "title", title);
		return null;
	}

	public void stop() {
		if (!live && !starting) return;
		send("t", Protocol.LIVE_STOP);
		over();
	}

	private void over() {
		boolean was = live;
		live = false;
		starting = false;
		viewers = 0;
		myView = null;
		have = 0;
		tuneHave = 0;
		open = 0;
		myLevel = 0;
		phone.music.deck.tap(false);
		if (was) said.clear();
		if (was && mic && !phone.calls.showing()) host.mic(false);
		mic = false;
	}

	public void toggleMute() {
		muted = !muted;
	}

	public void flip() {
		selfie = !selfie;
		sender.reset();
	}

	/** Opens somebody's stream. */
	public void watch(String id) {
		if (live || starting || id == null || id.isEmpty() || id.equals(host.playerId())) return;
		if (id.equals(watchId)) return;
		leave();
		note = "";
		watchId = id;
		Info i = find(id);
		watchName = i == null ? "" : i.name;
		watchTitle = i == null ? "" : i.title;
		watchViewers = i == null ? 0 : i.viewers;
		joined = false;
		receiver.reset();
		said.clear();
		send("t", Protocol.LIVE_WATCH, "id", id);
	}

	public void leave() {
		if (watchId.isEmpty()) return;
		send("t", Protocol.LIVE_LEAVE);
		left();
	}

	private void left() {
		watchId = "";
		joined = false;
		theirLevel = 0;
		said.clear();
		receiver.reset();
		// The speaker that played the stream is let go, unless something else is using the sound.
		if (!phone.calls.showing() && !phone.recorder.recording() && !live) host.mic(false);
	}

	public void say(String text) {
		String t = text == null ? "" : text.trim();
		if (t.isEmpty() || (!live && !joined)) return;
		send("t", Protocol.LIVE_SAY, "text", t);
	}

	public void heart() {
		if (joined) send("t", Protocol.LIVE_HEART);
	}

	public Info find(String id) {
		for (Info i : lives) {
			if (i.id.equals(id)) return i;
		}
		return null;
	}

	// ---------------------------------------------------------------- from the server

	void reset() {
		over();
		if (!watchId.isEmpty()) left();
		lives.clear();
		said.clear();
		synced = false;
		note = "";
		hearts = 0;
	}

	/** Takes a packet; returns something to notify about, or null. */
	Note apply(Map<String, Object> p) {
		long now = host.nowMillis();
		switch (Json.str(p.get("t"), "")) {
			case Protocol.LIVE_STATE -> {
				lives.clear();
				for (Object o : Json.list(p.get("lives"))) {
					Map<String, Object> m = Json.obj(o);
					Info i = new Info();
					i.id = Json.str(m.get("id"), "");
					i.name = Json.str(m.get("name"), "Player");
					i.title = Json.str(m.get("title"), "");
					i.since = now - Json.num(m.get("ago"), 0);
					i.viewers = (int) Json.num(m.get("viewers"), 0);
					if (!i.id.isEmpty()) lives.add(i);
				}
				synced = true;
			}
			case Protocol.LIVE_ON -> {
				if (!starting) return null;
				starting = false;
				live = true;
				title = Json.str(p.get("title"), title);
				since = now;
				viewers = 0;
				hearts = 0;
				said.clear();
				sender.reset();
				ticks = 0;
				budgetFrom = 0;
				budgetChars = 0;
				state[0] = 0;
				state[1] = 0;
				mic = !phone.calls.showing() && host.mic(true);
				phone.music.deck.tap(true);
				Info i = new Info();
				i.id = host.playerId();
				i.name = host.playerName();
				i.title = title;
				i.since = now;
				lives.removeIf(o -> o.id.equals(i.id));
				lives.add(i);
			}
			case Protocol.LIVE_NEW -> {
				Info i = new Info();
				i.id = Json.str(p.get("id"), "");
				i.name = Json.str(p.get("name"), "Player");
				i.title = Json.str(p.get("title"), "");
				i.since = now;
				if (i.id.isEmpty()) return null;
				lives.removeIf(o -> o.id.equals(i.id));
				lives.add(i);
				return new Note(i.name + " is live", i.title.isEmpty() ? "Tap to watch" : i.title, i.id);
			}
			case Protocol.LIVE_END -> {
				String id = Json.str(p.get("id"), "");
				lives.removeIf(o -> o.id.equals(id));
				if (id.equals(host.playerId())) {
					if (live || starting) {
						note = "Your stream has ended";
						over();
					}
				} else if (id.equals(watchId)) {
					note = (watchName.isEmpty() ? "The stream" : watchName + "'s stream") + " has ended";
					left();
				}
			}
			case Protocol.LIVE_IN -> {
				String id = Json.str(p.get("id"), "");
				if (!id.equals(watchId)) return null;
				joined = true;
				watchName = Json.str(p.get("name"), watchName);
				watchTitle = Json.str(p.get("title"), watchTitle);
				watchViewers = (int) Json.num(p.get("viewers"), 1);
				hearts = Json.num(p.get("hearts"), 0);
				watchSince = now - Json.num(p.get("ago"), 0);
			}
			case Protocol.LIVE_KEY -> sender.reset();
			case Protocol.LIVE_COUNT -> {
				String id = Json.str(p.get("id"), "");
				int n = (int) Json.num(p.get("viewers"), 0);
				Info i = find(id);
				if (i != null) i.viewers = n;
				if (live && id.equals(host.playerId())) viewers = n;
				if (id.equals(watchId)) watchViewers = n;
			}
			case Protocol.LIVE_SAID -> {
				if (!live && !joined) return null;
				said.add(new Said(Json.str(p.get("from"), ""), Json.str(p.get("name"), "Player"), Json.str(p.get("text"), "")));
				while (said.size() > SAID_MAX) said.remove(0);
			}
			case Protocol.LIVE_HEART -> {
				if (live || joined) hearts = Json.num(p.get("n"), hearts + 1);
			}
			case Protocol.LIVE_FRAME -> {
				if (joined) receiver.take(p);
			}
			case Protocol.LIVE_VOICE -> {
				if (!joined) return null;
				String d = Json.str(p.get("d"), "");
				if (d.isEmpty() || d.length() > Protocol.VOICE_CHARS) return null;
				short[] pcm;
				try {
					pcm = Voice.decode(Base64.getDecoder().decode(d));
				} catch (IllegalArgumentException e) {
					return null;
				}
				if (pcm == null) return null;
				long sum = 0;
				for (short s : pcm) sum += (long) s * s;
				theirLevel = Math.max(theirLevel, level(Math.sqrt(sum / (double) pcm.length)));
				played += pcm.length;
				// A call that is on has the speaker.
				if (!phone.calls.showing()) host.speaker(pcm, pcm.length);
			}
			case Protocol.LIVE_ERR -> {
				note = Json.str(p.get("text"), "That did not work");
				if (starting) over();
				if (!watchId.isEmpty() && !joined) left();
			}
			default -> {
			}
		}
		return null;
	}

	private static float level(double rms) {
		if (rms < 60) return 0;
		return (float) Math.max(0, Math.min(1, Math.log10(rms / 60) / 2.2));
	}

	// ---------------------------------------------------------------- every tick

	void tick() {
		theirLevel *= 0.8f;
		myLevel *= 0.7f;
		if (!live) return;
		ticks++;
		sound();
		// Every second tick: a stream goes to many, so it films at half the pace of a call.
		if (ticks % (20 / Protocol.LIVE_FPS) == 0) film();
	}

	private void film() {
		if (ticks - budgetFrom >= 20 || ticks < budgetFrom) {
			budgetFrom = ticks;
			budgetChars = 0;
		}
		if (budgetChars > Protocol.LIVE_BUDGET_CHARS) return;
		int[] px = host.viewPixels(Calls.W, Calls.H, selfie);
		if (px == null || px.length < Calls.W * Calls.H) return;
		myView = px;
		// Nobody watches: the camera stays on for the maker's own screen, and nothing is sent.
		if (viewers <= 0) {
			sender.reset();
			return;
		}
		framesSent++;
		for (String packet : sender.picture(px)) {
			budgetChars += packet.length();
			host.send(packet);
		}
	}

	/** The microphone and the music that plays, mixed, in pieces of 40 ms. */
	private void sound() {
		if (phone.calls.showing()) {
			// The call has the microphone; the stream is silent meanwhile.
			mic = false;
			have = 0;
			return;
		}
		// The microphone may have appeared since, or a call that took it may be over.
		if (!mic && ticks % 20 == 1) mic = host.mic(true);
		if (mic) {
			while (true) {
				int got = host.micRead(heard, have, heard.length - have);
				if (got <= 0) break;
				have += got;
				if (have >= heard.length) {
					// Fallen behind: the oldest goes.
					System.arraycopy(heard, FRAME, heard, 0, heard.length - FRAME);
					have -= FRAME;
				}
				if (got < FRAME) break;
			}
		}
		while (true) {
			int got = phone.music.deck.tapRead(tune, tuneHave, tune.length - tuneHave);
			if (got <= 0) break;
			tuneHave += got;
			if (tuneHave >= tune.length) break;
		}
		// The microphone sets the pace; where there is none, or it has nothing, the music does.
		while (have >= FRAME || tuneHave >= (mic ? FRAME * 4 : FRAME)) {
			int m = Math.min(FRAME, have), t = Math.min(FRAME, tuneHave);
			for (int i = 0; i < FRAME; i++) {
				int v = (i < m && !muted ? heard[i] : 0) + (i < t ? tune[i] : 0);
				mix[i] = (short) Math.max(-32768, Math.min(32767, v));
			}
			System.arraycopy(heard, m, heard, 0, have - m);
			have -= m;
			System.arraycopy(tune, t, tune, 0, tuneHave - t);
			tuneHave -= t;
			frame();
		}
	}

	private void frame() {
		long sum = 0;
		for (int i = 0; i < FRAME; i++) sum += (long) mix[i] * mix[i];
		double loud = Math.sqrt(sum / (double) FRAME);
		myLevel = Math.max(myLevel, level(loud));
		if (sum == 0) {
			// Muted, and no music: nothing to send, and the next sound starts from a clean slate.
			open = 0;
			state[0] = 0;
			state[1] = 0;
			return;
		}
		if (loud >= OPEN_AT) open = HANG;
		else if (open > 0) open--;
		if (open <= 0 || viewers <= 0) return;
		byte[] packet = Voice.encode(mix, 0, state);
		host.send(Json.write(Json.map("t", Protocol.LIVE_VOICE, "d", Base64.getEncoder().encodeToString(packet), "n", ++voiceN)));
		voiceSent++;
	}
}
