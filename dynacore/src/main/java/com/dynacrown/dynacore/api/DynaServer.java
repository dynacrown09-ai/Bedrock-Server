package com.dynacrown.dynacore.api;

import java.nio.file.Path;
import java.util.UUID;

/** What Dyna's Core gives one mod. */
public interface DynaServer {
	/** The mod's name for itself, from its {@code dyna.mod.json}. */
	String id();

	/** The mod's own folder on the server, {@code dynacore/data/<id>}. It exists, and so do the folders the mod asked for. */
	Path folder();

	/**
	 * Sends {@code data} to a player on one of the mod's channels. False when the player is not
	 * there, their game does not have the mod, or the packet is larger than the game carries.
	 */
	boolean send(UUID player, String channel, byte[] data);

	/** Whether this player's game has the mod. */
	boolean has(UUID player);

	/** A line in the server's log, under the mod's name. */
	void log(String text);

	/** The same, as a warning. */
	void warn(String text);
}
