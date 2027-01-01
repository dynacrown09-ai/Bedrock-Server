package com.dynacrown.dynalaptop.core;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * The laptop's line to the Pocket Phone mod, where that mod is on the same server. Neither mod
 * needs the other: the phone's door is looked up by its name, and where it is not there the
 * laptop goes on without Dyna Cloud.
 *
 * <p>Through it a laptop checks a Dyna Cloud password, and the phone reads and writes the files
 * of its owner's laptop once they have signed in on one.
 */
public final class PhoneLink {
	private static final String DOOR = "com.dynacrown.pocketphone.core.Doorway";
	private static Method drive;

	private PhoneLink() {
	}

	/** Joins the laptops to the phones. False when there is no Pocket Phone mod here (or one too old to have the door). */
	public static boolean start(Desks desks) {
		try {
			Class<?> door = Class.forName(DOOR);
			Method account = door.getMethod("account", UUID.class), check = door.getMethod("check", UUID.class, String.class);
			Method offer = door.getMethod("drive", BiFunction.class);
			desks.cloud(new Cloud() {
				@Override
				public boolean account(UUID player) {
					try {
						return Boolean.TRUE.equals(account.invoke(null, player));
					} catch (ReflectiveOperationException | RuntimeException e) {
						return false;
					}
				}

				@Override
				public String check(UUID player, String password) {
					try {
						return (String) check.invoke(null, player, password);
					} catch (ReflectiveOperationException | RuntimeException e) {
						return "Dyna Cloud cannot be reached.";
					}
				}
			});
			BiFunction<UUID, String[], List<String[]>> handler = (player, words) -> answer(desks, player, words);
			offer.invoke(null, handler);
			drive = offer;
			return true;
		} catch (ClassNotFoundException | NoSuchMethodException e) {
			return false;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** The laptops end: the phones have no drive to ask any more. */
	public static void stop() {
		Method offer = drive;
		drive = null;
		if (offer == null) return;
		try {
			offer.invoke(null, (Object) null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// The phones are gone already.
		}
	}

	/** What the drive answers the phone; the words are those of the phone's door. */
	static List<String[]> answer(Desks desks, UUID player, String[] words) {
		List<String[]> rows = new ArrayList<>();
		if (player == null || words == null || words.length == 0) return rows;
		switch (words[0]) {
			case "on" -> {
				if (desks.driveOn(player)) rows.add(new String[] {"on"});
			}
			case "list" -> {
				for (Desk.File f : desks.driveFiles(player)) rows.add(new String[] {f.kind(), f.name(), f.body()});
			}
			case "save" -> {
				if (words.length < 4) rows.add(new String[] {"Nothing to save."});
				else {
					String problem = desks.driveSave(player, words[1], words[2], words[3]);
					if (problem != null) rows.add(new String[] {problem});
				}
			}
			case "delete" -> {
				if (words.length > 1 && desks.driveDelete(player, words[1])) rows.add(new String[] {"deleted"});
			}
			default -> {
			}
		}
		return rows;
	}
}
