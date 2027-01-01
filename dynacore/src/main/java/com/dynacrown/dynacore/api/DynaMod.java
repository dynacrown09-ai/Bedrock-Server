package com.dynacrown.dynacore.api;

import java.util.UUID;

/**
 * The server's half of a mod, as Dyna's Core runs it on a Paper server.
 *
 * <p>A mod's jar names one class that implements this in its {@code dyna.mod.json}
 * ({@code "server": "my.mod.paper.MySide"}). Dyna's Core makes one object of it (it needs a
 * constructor without arguments), and calls everything below on the server's own thread. The
 * class may use the Bukkit and Paper API freely: it runs inside the server. It must not use
 * anything of Fabric or of the game's own code, which a Paper server does not have under those names.
 */
public interface DynaMod {
	/** The server is up, or the jar was just put into {@code dyna_mod}: the mod's folder and its channels are ready. */
	void start(DynaServer server) throws Exception;

	/** Twenty times a second. */
	default void tick() {
	}

	/** A player came in. Whether their game has the mod is not known yet: see {@link #ready}. */
	default void joined(UUID player, String name) {
	}

	/** This player's game has the mod: it listens on one of the mod's channels, so packets reach it from now on. */
	default void ready(UUID player) {
	}

	/** A player left. */
	default void left(UUID player) {
	}

	/** What a player's game sent on one of the mod's channels; {@code data} is what followed the channel's name. */
	default void received(UUID player, String channel, byte[] data) {
	}

	/** The server stops: the last moment to write things down. */
	default void stop() {
	}
}
