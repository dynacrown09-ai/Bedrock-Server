package com.dynacrown.pocketphone.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Everything the server does for the phone: routes packets to Messages, DynaBook, DynaTok,
 * Bluetooth, DynaBank and the Shop, and saves what must be kept.
 *
 * <p>A player's phone must sign in to Dyna Cloud first ({@link CloudBook}). Until then the other
 * parts do not know the player is there: nothing is sent to them and nothing is taken from them.
 */
public final class PhoneServer {
	public final MessageBook messages;
	public final SocialBook social;
	public final LinkBook link;
	public final ClipBook clips;
	public final CallBook calls;
	public final CloudBook cloud;
	/** DynaBank and the Shop. */
	public final BankBook bank;
	/** DynaStream: who is live and who watches. */
	public final LiveBook lives;
	/** DynaLock: the doors and chests that open only from a phone. */
	public final LockBook locks;

	/** The players whose torch is on. Not written down: a torch is off after the player has left. */
	private final java.util.Set<String> lamps = new java.util.concurrent.ConcurrentHashMap<String, Boolean>().keySet(Boolean.TRUE);

	/** True while this player's torch is on. */
	public boolean lampOn(String id) {
		return lamps.contains(id);
	}

	/** Whether any torch is on at all: the world's side has nothing to do otherwise. */
	public boolean anyLamp() {
		return !lamps.isEmpty();
	}

	/** Without knowledge of where players are: Bluetooth then reaches everyone who is online. */
	public PhoneServer(MessageBook.Out out, LongSupplier clock) {
		this(out, clock, (a, b) -> true);
	}

	/** Without knowledge of inventories: the bank is there, but nothing can be paid in or sold. */
	public PhoneServer(MessageBook.Out out, LongSupplier clock, LinkBook.Reach reach) {
		this(out, clock, reach, BankBook.NOTHING);
	}

	public PhoneServer(MessageBook.Out out, LongSupplier clock, LinkBook.Reach reach, BankBook.Pockets pockets) {
		this(out, clock, reach, pockets, LockBook.NOWHERE);
	}

	/** With {@code doors}, the world as DynaLock needs it: what stands where, and a way to swing a door. */
	public PhoneServer(MessageBook.Out out, LongSupplier clock, LinkBook.Reach reach, BankBook.Pockets pockets, LockBook.Doors doors) {
		lives = new LiveBook(out, clock);
		locks = new LockBook(out, clock, doors);
		bank = new BankBook(out, clock, pockets);
		messages = new MessageBook(out, clock);
		social = new SocialBook(out, clock);
		link = new LinkBook(out, clock, reach);
		clips = new ClipBook(out, clock);
		clips.admins(admins::contains);
		this.out = out;
		calls = new CallBook(out, clock);
		cloud = new CloudBook(out, clock, new CloudBook.Gate() {
			@Override
			public void in(String id, String name) {
				social.join(id, name);
				messages.join(id, name);
				link.join(id);
				clips.join(id, name);
				calls.join(id, name);
				bank.join(id, name);
				lives.join(id, name);
				locks.join(id, name);
			}

			@Override
			public void out(String id) {
				social.leave(id);
				messages.leave(id);
				link.leave(id);
				clips.leave(id);
				calls.leave(id);
				bank.leave(id);
				lives.leave(id);
				locks.leave(id);
			}
		});
	}

	private final MessageBook.Out out;
	private final java.util.Set<String> admins = new java.util.HashSet<>();

	/**
	 * The world says whether a player is one of its admins: an operator of the server, or the
	 * owner of a single player world. An admin's camera films a minute instead of twenty seconds.
	 * The phone is told when that changes, and each time it says hello.
	 */
	public void admin(String id, boolean on) {
		if (on ? admins.add(id) : admins.remove(id)) tellAdmin(id);
	}

	public boolean admin(String id) {
		return admins.contains(id);
	}

	private void tellAdmin(String id) {
		out.send(id, Json.write(Json.map("t", Protocol.ADMIN, "on", admins.contains(id))));
	}

	/** Dyna Drive: the phone reads and writes the files of its owner's laptop, through the {@link Doorway}. */
	private void drive(String id, String type, Map<String, Object> p) {
		String err = "";
		if (Doorway.ask(id, "on") == null) {
			out.send(id, Json.write(Json.map("t", Protocol.DRIVE_FILES, "state", "none", "files", new java.util.ArrayList<>())));
			return;
		}
		if (type.equals(Protocol.DRIVE_SAVE)) {
			String body = Json.str(p.get("body"), "");
			if (body.length() > Protocol.DRIVE_BODY) err = "That is too long for the laptop.";
			else {
				java.util.List<String[]> said = Doorway.ask(id, "save", Json.str(p.get("kind"), "note"), Json.str(p.get("name"), ""), body);
				if (said == null) err = "The laptop's drive cannot be reached.";
				else if (!said.isEmpty() && said.get(0).length > 0) err = said.get(0)[0];
			}
		} else if (type.equals(Protocol.DRIVE_DEL)) {
			Doorway.ask(id, "delete", Json.str(p.get("name"), ""));
		}
		java.util.List<String[]> on = Doorway.ask(id, "on");
		java.util.List<Object> files = new java.util.ArrayList<>();
		boolean open = on != null && !on.isEmpty();
		if (open) {
			java.util.List<String[]> rows = Doorway.ask(id, "list");
			if (rows != null) for (String[] r : rows) if (r.length >= 3) files.add(Json.map("kind", r[0], "name", r[1], "body", r[2]));
		}
		Map<String, Object> m = Json.map("t", Protocol.DRIVE_FILES, "state", open ? "on" : "off", "files", files);
		if (!err.isEmpty()) m.put("err", err);
		out.send(id, Json.write(m));
	}

	/** A player came onto the server. Their phone has still to sign in. */
	public void join(String id, String name) {
		locks.seen(id, name);
		cloud.join(id, name);
	}

	public void leave(String id) {
		admins.remove(id);
		lamps.remove(id);
		cloud.leave(id);
		locks.gone(id);
	}

	/** Handles one packet from a client. {@code id} must come from the connection. */
	public void handle(String id, String json) {
		if (json == null || json.length() > Protocol.MAX_C2S_CHARS) return;
		Map<String, Object> p = Json.readObject(json);
		String type = Json.str(p.get("t"), "");
		if (type.startsWith(Protocol.CLOUD)) {
			cloud.handle(id, p);
		} else if (!cloud.signedIn(id)) {
			cloud.refuse(id);
		} else if (type.equals(Protocol.LAMP_SET)) {
			if (Boolean.TRUE.equals(p.get("on"))) lamps.add(id);
			else lamps.remove(id);
		} else if (type.startsWith(Protocol.CALL)) {
			calls.handle(id, p);
		} else if (type.startsWith(Protocol.LIVE)) {
			lives.handle(id, p);
		} else if (type.startsWith(Protocol.LOCK)) {
			locks.handle(id, p);
		} else if (type.startsWith(Protocol.BT)) {
			link.handle(id, p);
		} else if (type.startsWith(Protocol.TOK)) {
			clips.handle(id, p);
		} else if (type.startsWith(Protocol.BANK) || type.startsWith(Protocol.SHOP)) {
			bank.handle(id, p);
		} else if (type.startsWith(Protocol.DB)) {
			social.handle(id, p);
		} else if (type.startsWith(Protocol.DRIVE)) {
			drive(id, type, p);
		} else {
			if (type.equals(Protocol.HELLO)) tellAdmin(id);
			messages.handle(id, json);
		}
	}

	public boolean dirty() {
		return messages.dirty() || social.dirty() || clips.dirty() || cloud.dirty() || bank.dirty() || locks.dirty();
	}

	/**
	 * True when something has changed that should not wait for the next regular saving: money and
	 * the things in the shop exist nowhere but in the bank's file.
	 */
	public boolean urgent() {
		return bank.dirty() || locks.dirty();
	}

	/** Loads both stores from a folder. Problems with one file do not stop the other from loading. */
	public void load(Path dir) throws IOException {
		IOException problem = null;
		try {
			messages.load(dir.resolve("messages.json"));
		} catch (IOException e) {
			problem = e;
		}
		Path file = dir.resolve("dynabook.json");
		if (Files.isRegularFile(file)) {
			try {
				social.fromJson(Files.readString(file, StandardCharsets.UTF_8));
			} catch (RuntimeException e) {
				Files.move(file, file.resolveSibling("dynabook.json.broken"), StandardCopyOption.REPLACE_EXISTING);
				problem = new IOException("saved DynaBook posts were unreadable and have been set aside", e);
			}
		}
		try {
			clips.load(dir);
		} catch (IOException e) {
			problem = e;
		}
		try {
			cloud.load(dir);
		} catch (IOException e) {
			problem = e;
		}
		try {
			bank.load(dir);
		} catch (IOException e) {
			problem = e;
		}
		try {
			locks.load(dir);
		} catch (IOException e) {
			problem = e;
		}
		if (problem != null) throw problem;
	}

	public void save(Path dir) throws IOException {
		Files.createDirectories(dir);
		if (messages.dirty()) messages.save(dir.resolve("messages.json"));
		if (social.dirty()) {
			Path file = dir.resolve("dynabook.json");
			Path tmp = dir.resolve("dynabook.json.tmp");
			Files.writeString(tmp, social.toJson(), StandardCharsets.UTF_8);
			Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
			social.saved();
		}
		if (clips.dirty()) clips.save(dir);
		if (cloud.dirty()) cloud.save(dir);
		if (bank.dirty()) bank.save(dir);
		if (locks.dirty()) locks.save(dir);
	}
}
