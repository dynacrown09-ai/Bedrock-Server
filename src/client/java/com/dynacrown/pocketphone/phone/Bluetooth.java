package com.dynacrown.pocketphone.phone;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * Bluetooth: phones within {@link Protocol#BT_REACH} blocks can be paired, send each other photos
 * and videos, and play a game for two. Everything travels as packets through the server, which
 * passes them on only while the two players are close.
 *
 * Nothing from another phone is trusted: only paired phones may send, sizes are limited, parts must
 * arrive in order, and a file is saved only after it has been read as a picture or a video.
 */
public final class Bluetooth {
	public static final String DATA_KEY = "bt.paired";
	public static final int MAX_PAIRED = 12;
	/** Parts sent in one tick: 2 x 6000 bytes, 20 times a second. */
	private static final int PARTS_PER_TICK = 2;
	private static final long ASK_TIMEOUT = 15_000, DONE_TIMEOUT = 10_000, IDLE_TIMEOUT = 15_000;

	public enum Kind { PHOTO, VIDEO }

	public enum State { RUNNING, DONE, FAILED }

	public record Device(String id, String name, double distance, boolean paired) {
	}

	/** One file on its way, in either direction. */
	public static final class Transfer {
		public final String peer, peerName, name;
		public final Kind kind;
		public final boolean incoming;
		public final int size;
		public int moved;
		public State state = State.RUNNING;
		/** Why it failed, or under which name it was saved. */
		public String note = "";

		Transfer(String peer, String peerName, Kind kind, String name, int size, boolean incoming) {
			this.peer = peer;
			this.peerName = peerName;
			this.kind = kind;
			this.name = name;
			this.size = size;
			this.incoming = incoming;
		}

		public double progress() {
			return size <= 0 ? 1 : Math.min(1, moved / (double) size);
		}
	}

	public enum GameState { INVITING, INVITED, PLAYING, WON, LOST, DRAW, GONE }

	/**
	 * A game against a paired phone; {@link Games} has the rules. Cells: 0 empty, 1 mine, 2 theirs.
	 * In Sea Battle {@code cells} is their sea as far as we know it (0 not shot at, 1 water, 2 a hit)
	 * and {@code own} is ours (0 water, 1 ship, 2 their shot into water, 3 their hit).
	 */
	public static final class Game {
		public final String peer, peerName;
		/** Which game: one of {@link Games#ALL}. */
		public final String kind;
		public final int[] cells;
		public final int[] own;
		/** Sea Battle: the cell we shot at and have not heard about yet, or -1. */
		public int shot = -1;
		/** Phone Pong: the table, from the moment both are in. */
		public Pong pong;
		/** The one who invited plays X and starts. */
		public final boolean iAmX;
		public boolean myTurn;
		public GameState state;
		/** The three cells of the winning line, or null. */
		public int[] line;

		Game(String peer, String peerName, boolean inviter, String kind, java.util.Random luck) {
			this.peer = peer;
			this.peerName = peerName;
			this.kind = kind;
			this.cells = new int[Games.cells(kind)];
			this.own = new int[Games.SEA.equals(kind) ? cells.length : 0];
			if (own.length > 0) {
				boolean[] fleet = Games.seaFleet(luck);
				for (int i = 0; i < own.length; i++) own[i] = fleet[i] ? 1 : 0;
			}
			this.iAmX = inviter;
			this.state = inviter ? GameState.INVITING : GameState.INVITED;
		}

		public boolean over() {
			return state == GameState.WON || state == GameState.LOST || state == GameState.DRAW || state == GameState.GONE;
		}
	}

	private static final int[][] LINES = {{0, 1, 2}, {3, 4, 5}, {6, 7, 8}, {0, 3, 6}, {1, 4, 7}, {2, 5, 8}, {0, 4, 8}, {2, 4, 6}};

	/** The winning line of {@code who} on a board, or null. */
	public static int[] lineOf(int[] cells, int who) {
		for (int[] l : LINES) {
			if (cells[l[0]] == who && cells[l[1]] == who && cells[l[2]] == who) return l;
		}
		return null;
	}

	private static final class Incoming {
		Transfer t;
		String id;
		ByteArrayOutputStream data = new ByteArrayOutputStream();
		int next, parts;
		long lastAt;
	}

	private final Phone phone;
	private Map<String, String> paired;
	/** Phones that asked to connect and wait for an answer: id to name. */
	private final Map<String, String> requests = new LinkedHashMap<>();
	private String asking, askingName;
	private long askedAt;

	private Transfer out;
	private byte[] outData;
	private String outId;
	private int outPart, outParts;
	private long outLastAt;
	private int ids;
	private final Map<String, Incoming> in = new HashMap<>();
	private final List<Transfer> recent = new ArrayList<>();
	private Game game;
	/** Where ships go in Sea Battle. */
	private final java.util.Random luck = new java.util.Random();

	Bluetooth(Phone phone) {
		this.phone = phone;
	}

	// ------------------------------------------------------------------ switch and devices

	public boolean on() {
		return phone.store.bluetooth;
	}

	public void setOn(boolean on) {
		if (phone.store.bluetooth == on) return;
		phone.store.bluetooth = on;
		if (!on) {
			if (out != null) fail(out, "Bluetooth was turned off");
			for (Incoming i : in.values()) fail(i.t, "Bluetooth was turned off");
			in.clear();
			requests.clear();
			asking = null;
			if (game != null && !game.over()) quitGame();
		}
		phone.save();
	}

	private Map<String, String> paired() {
		if (paired == null) {
			paired = new LinkedHashMap<>();
			for (String line : phone.store.data(DATA_KEY).split("\n")) {
				int eq = line.indexOf('=');
				if (eq > 0 && paired.size() < MAX_PAIRED) paired.put(line.substring(0, eq), line.substring(eq + 1));
			}
		}
		return paired;
	}

	private void savePaired() {
		StringBuilder b = new StringBuilder();
		for (Map.Entry<String, String> e : paired().entrySet()) b.append(e.getKey()).append('=').append(e.getValue()).append('\n');
		phone.store.data(DATA_KEY, b.toString().trim());
		phone.save();
	}

	public boolean isPaired(String id) {
		return paired().containsKey(id);
	}

	/** Name of a phone we know: paired, or in reach. */
	public String nameOf(String id) {
		String n = paired().get(id);
		if (n != null) return n;
		for (Host.Nearby p : phone.host.nearbyPhones(Protocol.BT_REACH)) {
			if (p.id().equals(id)) return p.name();
		}
		return "A phone";
	}

	/** The phones in reach, nearest first. Empty while Bluetooth is off. */
	public List<Device> devices() {
		List<Device> list = new ArrayList<>();
		if (!on()) return list;
		for (Host.Nearby p : phone.host.nearbyPhones(Protocol.BT_REACH)) {
			if (p.id().equals(phone.host.playerId()) || p.distance() > Protocol.BT_REACH) continue;
			list.add(new Device(p.id(), p.name(), p.distance(), isPaired(p.id())));
		}
		list.sort((a, b) -> Double.compare(a.distance(), b.distance()));
		return list;
	}

	/** Paired phones that are not in reach right now: id to name. */
	public Map<String, String> pairedAway() {
		Map<String, String> away = new LinkedHashMap<>(paired());
		for (Device d : devices()) away.remove(d.id());
		return away;
	}

	public boolean inReach(String id) {
		for (Device d : devices()) {
			if (d.id().equals(id)) return true;
		}
		return false;
	}

	public double distance(String id) {
		for (Device d : devices()) {
			if (d.id().equals(id)) return d.distance();
		}
		return -1;
	}

	// ------------------------------------------------------------------ pairing

	public String asking() {
		return asking;
	}

	public Map<String, String> requests() {
		return requests;
	}

	/** Asks a phone in reach to connect. */
	public void pair(String id) {
		if (!on() || isPaired(id) || !inReach(id)) return;
		if (paired().size() >= MAX_PAIRED) {
			phone.toast("Forget a phone first");
			return;
		}
		if (requests.containsKey(id)) {
			accept(id);
			return;
		}
		asking = id;
		askingName = nameOf(id);
		askedAt = phone.host.nowMillis();
		send(id, Protocol.BT_PAIR, "name", phone.host.playerName());
	}

	public void accept(String id) {
		String name = requests.remove(id);
		if (name == null || !on()) return;
		if (paired().size() >= MAX_PAIRED) {
			send(id, Protocol.BT_NO);
			phone.toast("Forget a phone first");
			return;
		}
		paired().put(id, name);
		savePaired();
		send(id, Protocol.BT_OK, "name", phone.host.playerName());
	}

	public void decline(String id) {
		if (requests.remove(id) != null) send(id, Protocol.BT_NO);
	}

	public void forget(String id) {
		if (paired().remove(id) == null) return;
		savePaired();
		if (out != null && out.peer.equals(id)) fail(out, "Phone forgotten");
		in.values().removeIf(i -> {
			if (!i.t.peer.equals(id)) return false;
			fail(i.t, "Phone forgotten");
			return true;
		});
		if (game != null && game.peer.equals(id)) {
			if (!game.over()) quitGame();
			game = null;
		}
	}

	// ------------------------------------------------------------------ sending files

	/** The file being sent, or null. */
	public Transfer sending() {
		return out;
	}

	/** The last transfers, newest first; running ones included. */
	public List<Transfer> recent() {
		return recent;
	}

	/** Starts sending a photo or a video. Returns what is in the way, or null when it started. */
	public String send(String id, Kind kind, String name) {
		if (!on()) return "Bluetooth is off";
		if (!isPaired(id)) return "Pair with this phone first";
		if (!inReach(id)) return nameOf(id) + " is out of reach";
		if (out != null && out.state == State.RUNNING) return "Wait for the other file";
		byte[] data;
		if (kind == Kind.PHOTO) {
			data = phone.host.photoData(name);
		} else {
			try {
				Path file = Clip.dir(phone.host).resolve(name);
				data = name.contains("/") || name.contains("\\") || name.contains("..") || Files.size(file) > Protocol.BT_MAX_BYTES ? null : Files.readAllBytes(file);
			} catch (IOException e) {
				data = null;
			}
		}
		if (data == null || data.length == 0) return "That file cannot be read";
		if (data.length > Protocol.BT_MAX_BYTES) return "Too big to send (over 20 MB)";
		outData = data;
		outPart = 0;
		outParts = (data.length + partBytes() - 1) / partBytes();
		outId = Long.toString(phone.host.nowMillis(), 36) + "-" + (++ids);
		out = new Transfer(id, nameOf(id), kind, name, data.length, false);
		outLastAt = phone.host.nowMillis();
		remember(out);
		send(id, Protocol.BT_FILE, "id", outId, "kind", kind.name().toLowerCase(), "size", data.length, "parts", outParts);
		return null;
	}

	private static int partBytes() {
		return Protocol.BT_PART_CHARS / 4 * 3;
	}

	private void remember(Transfer t) {
		recent.add(0, t);
		while (recent.size() > 6) recent.remove(recent.size() - 1);
	}

	private void fail(Transfer t, String why) {
		if (t.state != State.RUNNING) return;
		t.state = State.FAILED;
		t.note = why;
		if (t == out) outData = null;
	}

	// ------------------------------------------------------------------ the game

	public Game game() {
		return game;
	}

	/** Makes the chance in games (where the ships lie) the same every time. For tests and pictures. */
	public void seed(long seed) {
		luck.setSeed(seed);
	}

	/** Invites a paired phone in reach to Three in a Row. Returns what is in the way, or null. */
	public String invite(String id) {
		return invite(id, Games.TTT);
	}

	/** Invites a paired phone in reach to a game, one of {@link Games#ALL}. Returns what is in the way, or null. */
	public String invite(String id, String kind) {
		if (!Games.known(kind)) return "No such game";
		if (!on()) return "Bluetooth is off";
		if (!isPaired(id)) return "Pair with this phone first";
		if (!inReach(id)) return nameOf(id) + " is out of reach";
		if (game != null && !game.over()) {
			if (game.peer.equals(id) && game.kind.equals(kind)) return null;
			quitGame();
		}
		game = new Game(id, nameOf(id), true, kind, luck);
		send(id, Protocol.BT_GAME, "op", "invite", "game", kind);
		return null;
	}

	public void acceptGame() {
		if (game == null || game.state != GameState.INVITED) return;
		game.state = GameState.PLAYING;
		game.myTurn = false;
		if (game.kind.equals(Games.PONG)) game.pong = new Pong(false, phone.host.nowMillis(), luck);
		send(game.peer, Protocol.BT_GAME, "op", "accept");
	}

	/** Puts my mark on a cell. False when that is not allowed right now. */
	public boolean move(int cell) {
		if (game == null || game.state != GameState.PLAYING || !game.myTurn) return false;
		if (game.kind.equals(Games.FOUR)) {
			// A move is a column; the disc falls.
			int at = Games.fourDrop(game.cells, cell);
			if (at < 0) return false;
			game.cells[at] = 1;
		} else if (cell < 0 || cell >= game.cells.length || game.cells[cell] != 0) {
			return false;
		} else if (game.kind.equals(Games.SEA)) {
			// A shot; what it hit, the other phone tells.
			game.shot = cell;
		} else {
			game.cells[cell] = 1;
		}
		game.myTurn = false;
		send(game.peer, Protocol.BT_GAME, "op", "move", "cell", cell);
		settle();
		return true;
	}

	/** Leaves the game and tells the other phone. */
	/**
	 * Phone Pong: moves the ball on to this moment and tells the other phone what it must hear.
	 * Called with every tick and every picture, so that a hit is decided when it happens.
	 */
	public void pongStep() {
		if (game == null || game.pong == null || game.state != GameState.PLAYING) return;
		for (Map<String, Object> e : game.pong.step(phone.host.nowMillis())) {
			Map<String, Object> p = Json.map("t", Protocol.BT_GAME, "to", game.peer, "op", "pong");
			p.putAll(e);
			phone.host.send(Json.write(p));
		}
		if (game.pong.lost()) game.state = GameState.LOST;
	}

	public void quitGame() {
		if (game == null) return;
		if (!game.over()) send(game.peer, Protocol.BT_GAME, "op", "quit");
		game = null;
	}

	private void settle() {
		if (game.kind.equals(Games.SEA)) return;
		boolean four = game.kind.equals(Games.FOUR);
		int[] mine = four ? Games.fourLine(game.cells, 1) : lineOf(game.cells, 1), theirs = four ? Games.fourLine(game.cells, 2) : lineOf(game.cells, 2);
		if (mine != null) {
			game.state = GameState.WON;
			game.line = mine;
		} else if (theirs != null) {
			game.state = GameState.LOST;
			game.line = theirs;
		} else {
			boolean full = true;
			for (int c : game.cells) full &= c != 0;
			if (full) game.state = GameState.DRAW;
		}
	}

	// ------------------------------------------------------------------ time

	void tick() {
		if (!on()) return;
		pongStep();
		long now = phone.host.nowMillis();
		if (asking != null && now - askedAt > ASK_TIMEOUT) {
			phone.toast(askingName + " did not answer");
			asking = null;
		}
		if (out != null && out.state == State.RUNNING) {
			for (int n = 0; n < PARTS_PER_TICK && outPart < outParts; n++) {
				int from = outPart * partBytes(), to = Math.min(outData.length, from + partBytes());
				byte[] part = java.util.Arrays.copyOfRange(outData, from, to);
				send(out.peer, Protocol.BT_PART, "id", outId, "i", outPart, "d", Base64.getEncoder().encodeToString(part));
				outPart++;
				out.moved = to;
				outLastAt = now;
			}
			if (outPart >= outParts && now - outLastAt > DONE_TIMEOUT) fail(out, out.peerName + " did not confirm");
		}
		in.values().removeIf(i -> {
			if (now - i.lastAt <= IDLE_TIMEOUT) return false;
			fail(i.t, "Connection lost");
			return true;
		});
		if (phone.ticks % 20 == 0) {
			if (out != null && out.state == State.RUNNING && !inReach(out.peer)) fail(out, out.peerName + " went out of reach");
			if (game != null && !game.over() && !inReach(game.peer)) game.state = GameState.GONE;
			if (asking != null && !inReach(asking)) {
				phone.toast(askingName + " went out of reach");
				asking = null;
			}
			requests.keySet().removeIf(id -> !inReach(id));
		}
	}

	// ------------------------------------------------------------------ packets

	private void send(String to, String type, Object... more) {
		Map<String, Object> p = Json.map("t", type, "to", to);
		for (int i = 0; i + 1 < more.length; i += 2) p.put((String) more[i], more[i + 1]);
		phone.host.send(Json.write(p));
	}

	void onPacket(Map<String, Object> p) {
		if (!on()) return;
		String type = Json.str(p.get("t"), ""), from = Json.str(p.get("f"), "");
		if (from.isEmpty() || from.equals(phone.host.playerId())) return;
		switch (type) {
			case Protocol.BT_PAIR -> {
				String name = clean(Json.str(p.get("name"), ""));
				if (name.isEmpty() || !inReach(from)) return;
				if (isPaired(from)) {
					send(from, Protocol.BT_OK, "name", phone.host.playerName());
				} else if (requests.size() < 4 && requests.put(from, name) == null) {
					phone.notify("Bluetooth", name + " wants to connect", () -> phone.launch(new com.dynacrown.pocketphone.phone.apps.BluetoothApp()));
				}
			}
			case Protocol.BT_OK -> {
				if (!from.equals(asking)) return;
				String name = clean(Json.str(p.get("name"), ""));
				paired().put(from, name.isEmpty() ? askingName : name);
				savePaired();
				asking = null;
				phone.toast("Paired with " + paired().get(from));
			}
			case Protocol.BT_NO -> {
				if (!from.equals(asking)) return;
				phone.toast(askingName + " said no");
				asking = null;
			}
			case Protocol.BT_GONE -> {
				if (from.equals(asking)) {
					phone.toast(askingName + " is out of reach");
					asking = null;
				}
				if (out != null && out.peer.equals(from)) fail(out, out.peerName + " went out of reach");
				if (game != null && game.peer.equals(from) && !game.over()) game.state = GameState.GONE;
			}
			case Protocol.BT_FILE -> fileAnnounced(from, p);
			case Protocol.BT_PART -> partArrived(from, p);
			case Protocol.BT_DONE -> {
				if (out == null || out.state != State.RUNNING || !out.peer.equals(from) || !outId.equals(Json.str(p.get("id"), ""))) return;
				if (Json.bool(p.get("ok"), false) && outPart >= outParts) {
					out.state = State.DONE;
					out.moved = out.size;
					outData = null;
					phone.toast("Sent to " + out.peerName);
				} else {
					fail(out, clean(Json.str(p.get("why"), "Refused")));
				}
			}
			case Protocol.BT_GAME -> gamePacket(from, p);
			default -> {
			}
		}
	}

	/** Text from another phone, made safe to show: short, one line, plain characters. */
	private static String clean(String s) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < s.length() && b.length() < 24; i++) {
			char c = s.charAt(i);
			if (c >= 32 && c < 127 && c != '=') b.append(c);
		}
		return b.toString().trim();
	}

	private void refuse(String to, String id, String why) {
		send(to, Protocol.BT_DONE, "id", id, "ok", false, "why", why);
	}

	private void fileAnnounced(String from, Map<String, Object> p) {
		String id = Json.str(p.get("id"), "");
		if (id.isEmpty() || id.length() > 40) return;
		if (!isPaired(from)) {
			refuse(from, id, "Not paired");
			return;
		}
		long size = Json.num(p.get("size"), -1), parts = Json.num(p.get("parts"), -1);
		String k = Json.str(p.get("kind"), "");
		Kind kind = k.equals("photo") ? Kind.PHOTO : k.equals("video") ? Kind.VIDEO : null;
		if (kind == null || size <= 0 || size > Protocol.BT_MAX_BYTES || parts != (size + partBytes() - 1) / partBytes()) {
			refuse(from, id, size > Protocol.BT_MAX_BYTES ? "Too big" : "Not a file this phone takes");
			return;
		}
		if (in.containsKey(from)) {
			refuse(from, id, "Busy with another file");
			return;
		}
		Incoming i = new Incoming();
		i.id = id;
		i.parts = (int) parts;
		i.lastAt = phone.host.nowMillis();
		i.t = new Transfer(from, nameOf(from), kind, kind == Kind.PHOTO ? "Photo" : "Video", (int) size, true);
		in.put(from, i);
		remember(i.t);
	}

	private void partArrived(String from, Map<String, Object> p) {
		Incoming i = in.get(from);
		if (i == null || !i.id.equals(Json.str(p.get("id"), ""))) return;
		byte[] part;
		try {
			String d = Json.str(p.get("d"), "");
			part = d.length() > Protocol.BT_PART_CHARS ? null : Base64.getDecoder().decode(d);
		} catch (IllegalArgumentException e) {
			part = null;
		}
		if (part == null || part.length == 0 || Json.num(p.get("i"), -1) != i.next || i.data.size() + part.length > i.t.size) {
			in.remove(from);
			fail(i.t, "The file arrived damaged");
			refuse(from, i.id, "Damaged on the way");
			return;
		}
		i.data.write(part, 0, part.length);
		i.next++;
		i.t.moved = i.data.size();
		i.lastAt = phone.host.nowMillis();
		if (i.next < i.parts) return;
		in.remove(from);
		String saved = i.data.size() == i.t.size ? keep(i.t, i.data.toByteArray()) : null;
		if (saved == null) {
			fail(i.t, i.t.kind == Kind.PHOTO ? "That was not a picture" : "That was not a video");
			refuse(from, i.id, "Could not be opened");
			return;
		}
		i.t.state = State.DONE;
		i.t.note = saved;
		send(from, Protocol.BT_DONE, "id", i.id, "ok", true);
		boolean photo = i.t.kind == Kind.PHOTO;
		phone.notify("Bluetooth", (photo ? "Photo from " : "Video from ") + i.t.peerName,
				() -> phone.launch(new com.dynacrown.pocketphone.phone.apps.GalleryApp(!photo)));
	}

	/** Saves what arrived, after reading it as what it claims to be. The name it got, or null. */
	private String keep(Transfer t, byte[] data) {
		if (t.kind == Kind.PHOTO) return phone.host.savePhoto(t.peerName, data);
		return Clip.keep(Clip.dir(phone.host), phone.host.nowMillis(), data);
	}

	private void gamePacket(String from, Map<String, Object> p) {
		String op = Json.str(p.get("op"), "");
		if (!isPaired(from)) return;
		switch (op) {
			case "invite" -> {
				if (game != null && !game.over() && !game.peer.equals(from)) {
					send(from, Protocol.BT_GAME, "op", "quit");
					return;
				}
				// No word about which game: the one older phones know.
				String kind = Json.str(p.get("game"), Games.TTT);
				if (!Games.known(kind)) {
					send(from, Protocol.BT_GAME, "op", "quit");
					return;
				}
				if (game != null && game.peer.equals(from) && game.kind.equals(kind) && (game.state == GameState.INVITED || game.state == GameState.PLAYING)) return;
				game = new Game(from, nameOf(from), false, kind, luck);
				phone.notify("Bluetooth", game.peerName + " invites you to " + Games.name(kind), () -> phone.launch(com.dynacrown.pocketphone.phone.apps.BoardGameApp.of(kind)));
			}
			case "accept" -> {
				if (game == null || !game.peer.equals(from) || game.state != GameState.INVITING) return;
				game.state = GameState.PLAYING;
				game.myTurn = true;
				// Who invited serves first.
				if (game.kind.equals(Games.PONG)) game.pong = new Pong(true, phone.host.nowMillis(), luck);
			}
			case "pong" -> {
				if (game == null || !game.peer.equals(from) || game.state != GameState.PLAYING || game.pong == null) return;
				game.pong.hear(p, phone.host.nowMillis());
				if (game.pong.won()) game.state = GameState.WON;
			}
			case "move" -> {
				int cell = (int) Json.num(p.get("cell"), -1);
				if (game == null || !game.peer.equals(from) || game.state != GameState.PLAYING || game.myTurn) return;
				if (game.kind.equals(Games.SEA)) {
					// Not before they have heard about their last shot, and no cell twice.
					if (cell < 0 || cell >= game.own.length || game.own[cell] > 1) return;
					boolean hit = game.own[cell] == 1;
					game.own[cell] = hit ? 3 : 2;
					boolean sunk = true;
					for (int c : game.own) sunk &= c != 1;
					send(from, Protocol.BT_GAME, "op", "result", "cell", cell, "hit", hit, "over", sunk);
					if (sunk) game.state = GameState.LOST;
					else game.myTurn = true;
					return;
				}
				if (game.kind.equals(Games.FOUR)) {
					int at = Games.fourDrop(game.cells, cell);
					if (at < 0) return;
					game.cells[at] = 2;
				} else {
					if (cell < 0 || cell > 8 || game.cells[cell] != 0) return;
					game.cells[cell] = 2;
				}
				game.myTurn = true;
				settle();
			}
			case "result" -> {
				// What our shot hit. Only the shot we are waiting to hear about.
				int cell = (int) Json.num(p.get("cell"), -1);
				if (game == null || !game.peer.equals(from) || game.state != GameState.PLAYING || !game.kind.equals(Games.SEA) || game.shot < 0 || cell != game.shot) return;
				game.cells[cell] = Json.bool(p.get("hit"), false) ? 2 : 1;
				game.shot = -1;
				int hits = 0;
				for (int c : game.cells) hits += c == 2 ? 1 : 0;
				// Won when they say so, and only if we really have hit a whole fleet.
				if (Json.bool(p.get("over"), false) && hits >= Games.FLEET_CELLS) game.state = GameState.WON;
			}
			case "quit" -> {
				if (game != null && game.peer.equals(from) && !game.over()) game.state = GameState.GONE;
			}
			default -> {
			}
		}
	}
}
