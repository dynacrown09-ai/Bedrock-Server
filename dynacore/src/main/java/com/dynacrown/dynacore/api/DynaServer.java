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

	/**
	 * Holds a player back, or lets them go: while a mod holds a player, nothing that player's game
	 * sends reaches any other mod, nothing is passed on between them and other players, and they
	 * are not offered the mods' textures yet. For a mod that stands at the server's door, such as
	 * a sign-in. The hold ends by itself when the player leaves. (Since Dyna's Core 1.1.0; on an
	 * older one the call fails with a {@link LinkageError}.)
	 */
	void hold(UUID player, boolean held);

	/** A line in the server's log, under the mod's name. */
	void log(String text);

	/** The same, as a warning. */
	void warn(String text);
}
