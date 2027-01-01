package com.dynacrown.pocketphone.core;

import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * The phones' door for another mod on the same server (the Dyna Laptop). It speaks only in
 * things every program has, so the other mod needs none of this mod's classes to use it: it
 * looks this class up by name and is done where it is not there.
 *
 * <p>Through it the laptop asks whether a player has a Dyna Cloud account and whether a password
 * is theirs, and offers the phones a drive: the files of a player's laptop.
 */
public final class Doorway {
	/** The version of this door. A caller that knows a later one can tell what is missing. */
	public static final int VERSION = 1;
	private static volatile PhoneServer phones;
	private static volatile BiFunction<UUID, String[], List<String[]>> drive;

	private Doorway() {
	}

	/** The server's phones began (or, with null, ended). */
	public static void open(PhoneServer server) {
		phones = server;
	}

	/** True while there is a server with phones behind the door. */
	public static boolean open() {
		return phones != null;
	}

	/** Whether that player has made a Dyna Cloud account. */
	public static boolean account(UUID player) {
		PhoneServer s = phones;
		return s != null && player != null && s.cloud.hasAccount(player.toString());
	}

	/**
	 * Whether that is the player's Dyna Cloud password: null when it is, else the reason in a
	 * sentence. A wrong one counts as a wrong try on the phone does, so nobody gets more guesses
	 * by going to a laptop.
	 */
	public static String check(UUID player, String password) {
		PhoneServer s = phones;
		if (s == null || player == null) return "Dyna Cloud cannot be reached.";
		return s.cloud.check(player.toString(), password == null ? "" : password);
	}

	/**
	 * The laptop offers its drive. It is asked with a player and a few words, and answers with rows:
	 * <ul>
	 * <li>{@code on}: a row when that player's drive is open to the phone, none when not;</li>
	 * <li>{@code list}: a row of kind, name, body for each file;</li>
	 * <li>{@code save}, kind, name, body: no row when saved, else one row with the reason;</li>
	 * <li>{@code delete}, name: a row when it was there.</li>
	 * </ul>
	 * Null takes the drive away again.
	 */
	public static void drive(BiFunction<UUID, String[], List<String[]>> handler) {
		drive = handler;
	}

	/** Asks the drive, if a laptop mod has offered one; null when none has, or when it fails. */
	static List<String[]> ask(String player, String... words) {
		BiFunction<UUID, String[], List<String[]>> d = drive;
		if (d == null) return null;
		try {
			return d.apply(UUID.fromString(player), words);
		} catch (RuntimeException e) {
			return null;
		}
	}
}
