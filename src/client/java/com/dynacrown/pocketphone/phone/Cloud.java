package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.dynacrown.pocketphone.core.CloudBook;
import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * The phone's side of Dyna Cloud: whether it is signed in, signing up and in, and the faces of
 * the other players.
 *
 * <p>A new phone is not {@link #ready()}: it shows the sign-in page instead of the home screen.
 * After a sign-in the server hands out a key, which is kept with the phone's data; with it the
 * phone signs in by itself from then on. The password is sent once and kept nowhere on the phone.
 */
public final class Cloud {
	public enum State {
		/** The server does not run the mod: there is no Dyna Cloud to reach. */
		OFFLINE,
		/** Asked the server; no answer yet. */
		ASKING,
		/** This player has no account yet. */
		NEW,
		/** There is an account; the password is needed. */
		RETURNING,
		IN
	}

	private final Host host;
	private final Store store;
	private State state = State.OFFLINE;
	private boolean busy;
	private String error = "";
	private long waitUntil;
	private boolean skipped;
	private long tick;
	private long askedAt;

	private final Map<String, int[]> faces = new HashMap<>();
	private final Set<String> asked = new HashSet<>();
	private final Set<String> wanted = new LinkedHashSet<>();
	private int[] sentFace;

	/** Run when the phone has just signed in: the moment to ask the server for everything else. */
	Runnable onIn = () -> {
	};

	Cloud(Host host, Store store) {
		this.host = host;
		this.store = store;
	}

	/** After joining a server: asks where this phone stands. */
	void reset() {
		busy = false;
		error = "";
		waitUntil = 0;
		skipped = false;
		faces.clear();
		asked.clear();
		wanted.clear();
		sentFace = null;
		if (host.serverHasMod()) {
			state = State.ASKING;
			hello();
		} else {
			state = State.OFFLINE;
		}
	}

	private void hello() {
		askedAt = tick;
		host.send(Json.write(Json.map("t", Protocol.CLOUD_HELLO, "token", remembered() ? store.cloudToken : "")));
	}

	/** True when this phone has signed in as this player before. */
	public boolean remembered() {
		return !store.cloudId.isEmpty() && store.cloudId.equals(host.playerId());
	}

	public State state() {
		return state;
	}

	public boolean signedIn() {
		return state == State.IN;
	}

	/**
	 * True when the phone may be used: signed in; or known from before while the server has not
	 * said otherwise; or the owner chose to go on without, where there is no Dyna Cloud to reach.
	 */
	public boolean ready() {
		if (state == State.IN) return true;
		if (state == State.NEW || state == State.RETURNING) return false;
		return remembered() || state == State.OFFLINE && skipped;
	}

	/** Where there is no Dyna Cloud to reach, the phone can be used without it until there is. */
	public void skip() {
		if (state == State.OFFLINE) skipped = true;
	}

	public boolean busy() {
		return busy;
	}

	/** What the server said to the last try, or empty. */
	public String error() {
		return error;
	}

	/** Seconds until the next try is taken; 0 when one can be made now. */
	public int waitSeconds() {
		long left = waitUntil - host.nowMillis();
		return left <= 0 ? 0 : (int) ((left + 999) / 1000);
	}

	/** Makes the account. Returns what is wrong with the password, or null when it was sent. */
	public String signUp(String pass, String again) {
		if (state != State.NEW || busy) return "";
		String problem = CloudBook.problem(pass, host.playerName());
		if (problem == null && !pass.equals(again)) problem = "The two do not match";
		if (problem != null) {
			error = problem;
			return problem;
		}
		send(Protocol.CLOUD_NEW, pass);
		return null;
	}

	public String signIn(String pass) {
		if (state != State.RETURNING || busy) return "";
		if (pass.isEmpty()) {
			error = "Type your password";
			return error;
		}
		if (waitSeconds() > 0) return "";
		send(Protocol.CLOUD_IN, pass);
		return null;
	}

	private void send(String type, String pass) {
		busy = true;
		error = "";
		askedAt = tick;
		host.send(Json.write(Json.map("t", type, "pass", pass)));
	}

	/** Signs this phone out. The account stays; the phone asks for the password again. */
	public void signOut() {
		if (state != State.IN) return;
		host.send(Json.write(Json.map("t", Protocol.CLOUD_OUT)));
		store.cloudId = "";
		store.cloudToken = "";
		store.save();
		state = State.RETURNING;
		error = "";
		sentFace = null;
	}

	void tick() {
		tick++;
		// A server that never answers: ask again now and then, and do not keep the button busy for ever.
		if (state == State.ASKING && tick - askedAt > 100 && host.serverHasMod()) hello();
		if (busy && tick - askedAt > 100) {
			busy = false;
			error = "No answer. Try again";
		}
		if (state != State.IN) return;
		if (tick % 100 == 1) shareFace();
		if (!wanted.isEmpty() && tick % 4 == 0) {
			List<Object> ids = new ArrayList<>();
			for (String id : wanted) {
				if (ids.size() >= Protocol.FACES_PER_ASK) break;
				ids.add(id);
			}
			ids.forEach(wanted::remove);
			host.send(Json.write(Json.map("t", Protocol.CLOUD_FACES, "ids", ids)));
		}
	}

	/** Hands the player's face to the server when it is known and not the one handed in before. */
	private void shareFace() {
		int[] px = host.skinFace();
		if (px == null || px.length != Protocol.FACE_SIZE * Protocol.FACE_SIZE || java.util.Arrays.equals(px, sentFace)) return;
		sentFace = px.clone();
		byte[] b = new byte[Protocol.FACE_BYTES];
		for (int i = 0; i < px.length; i++) {
			b[i * 3] = (byte) (px[i] >> 16);
			b[i * 3 + 1] = (byte) (px[i] >> 8);
			b[i * 3 + 2] = (byte) px[i];
		}
		host.send(Json.write(Json.map("t", Protocol.CLOUD_FACE, "d", Base64.getEncoder().encodeToString(b))));
	}

	/**
	 * A player's face: 64 pixels, 0xFFRRGGBB, or null when they have none or it has not arrived.
	 * Asking is how the phone learns which faces it needs; they are fetched a few ticks later.
	 */
	public int[] face(String id) {
		if (id == null || id.isEmpty()) return null;
		if (id.equals(host.playerId())) {
			int[] own = host.skinFace();
			if (own != null && own.length == Protocol.FACE_SIZE * Protocol.FACE_SIZE) return opaque(own);
		}
		int[] f = faces.get(id);
		if (f == null && state == State.IN && asked.add(id)) wanted.add(id);
		return f;
	}

	private int[] ownOpaque;
	private int[] ownFrom;

	private int[] opaque(int[] px) {
		if (ownFrom != px) {
			ownFrom = px;
			ownOpaque = px.clone();
			for (int i = 0; i < ownOpaque.length; i++) ownOpaque[i] |= 0xFF000000;
		}
		return ownOpaque;
	}

	void apply(Map<String, Object> p) {
		switch (Json.str(p.get("t"), "")) {
			case Protocol.CLOUD_STATE -> {
				busy = false;
				long wait = Math.max(0, Math.min(3_600_000, Json.num(p.get("wait"), 0)));
				waitUntil = wait > 0 ? host.nowMillis() + wait : 0;
				if (Json.bool(p.get("in"), false)) {
					enter();
				} else {
					state = Json.bool(p.get("account"), false) ? State.RETURNING : State.NEW;
				}
			}
			case Protocol.CLOUD_OK -> {
				busy = false;
				error = "";
				String token = Json.str(p.get("token"), "");
				store.cloudId = host.playerId();
				store.cloudToken = token.length() <= 64 ? token : "";
				store.save();
				enter();
			}
			case Protocol.CLOUD_ERR -> {
				busy = false;
				error = com.dynacrown.pocketphone.core.MessageBook.clean(Json.str(p.get("text"), "Something went wrong"), 60, false);
				long wait = Math.max(0, Math.min(3_600_000, Json.num(p.get("wait"), 0)));
				if (wait > 0) waitUntil = host.nowMillis() + wait;
			}
			case Protocol.CLOUD_GOT -> {
				List<Object> list = Json.list(p.get("faces"));
				for (int k = 0; k < list.size() && k < 200; k++) {
					Map<String, Object> m = Json.obj(list.get(k));
					String id = Json.str(m.get("id"), "");
					if (id.isEmpty() || id.length() > 64) continue;
					int[] px = decode(Json.str(m.get("d"), ""));
					if (px == null) faces.remove(id);
					else if (faces.size() < 2000 || faces.containsKey(id)) faces.put(id, px);
					asked.add(id);
				}
			}
			default -> {
			}
		}
	}

	private static int[] decode(String d) {
		if (d.isEmpty() || d.length() > Protocol.FACE_BYTES * 2) return null;
		byte[] b;
		try {
			b = Base64.getDecoder().decode(d);
		} catch (IllegalArgumentException e) {
			return null;
		}
		if (b.length != Protocol.FACE_BYTES) return null;
		int[] px = new int[b.length / 3];
		for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | (b[i * 3] & 255) << 16 | (b[i * 3 + 1] & 255) << 8 | (b[i * 3 + 2] & 255);
		return px;
	}

	private void enter() {
		if (state == State.IN) return;
		state = State.IN;
		error = "";
		skipped = false;
		onIn.run();
		shareFace();
	}
}
