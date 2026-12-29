package com.dynacrown.pocketphone.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Everything the server does for the phone: routes packets to Messages, DynaBook, DynaTok and
 * Bluetooth, and saves what must be kept.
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

	/** Without knowledge of where players are: Bluetooth then reaches everyone who is online. */
	public PhoneServer(MessageBook.Out out, LongSupplier clock) {
		this(out, clock, (a, b) -> true);
	}

	public PhoneServer(MessageBook.Out out, LongSupplier clock, LinkBook.Reach reach) {
		messages = new MessageBook(out, clock);
		social = new SocialBook(out, clock);
		link = new LinkBook(out, clock, reach);
		clips = new ClipBook(out, clock);
		calls = new CallBook(out, clock);
		cloud = new CloudBook(out, clock, new CloudBook.Gate() {
			@Override
			public void in(String id, String name) {
				social.join(id, name);
				messages.join(id, name);
				link.join(id);
				clips.join(id, name);
				calls.join(id, name);
			}

			@Override
			public void out(String id) {
				social.leave(id);
				messages.leave(id);
				link.leave(id);
				clips.leave(id);
				calls.leave(id);
			}
		});
	}

	/** A player came onto the server. Their phone has still to sign in. */
	public void join(String id, String name) {
		cloud.join(id, name);
	}

	public void leave(String id) {
		cloud.leave(id);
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
		} else if (type.startsWith(Protocol.CALL)) {
			calls.handle(id, p);
		} else if (type.startsWith(Protocol.BT)) {
			link.handle(id, p);
		} else if (type.startsWith(Protocol.TOK)) {
			clips.handle(id, p);
		} else if (type.startsWith(Protocol.DB)) {
			social.handle(id, p);
		} else {
			messages.handle(id, json);
		}
	}

	public boolean dirty() {
		return messages.dirty() || social.dirty() || clips.dirty() || cloud.dirty();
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
	}
}
