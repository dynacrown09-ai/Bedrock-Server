package com.dynacrown.pocketphone.phone;

import java.nio.file.Path;
import java.util.List;

/**
 * Everything the phone needs from the outside world. Implemented by the Minecraft client glue
 * and by the browser preview (with fake data).
 */
public interface Host {
	record Player(String id, String name) {
	}

	enum Sound { CLICK, NOTIFY, SHUTTER, ERROR, ALARM }

	String playerName();

	String playerId();

	/** Stable name for the current world/server; waypoints are stored per world. */
	String worldId();

	double x();

	double y();

	double z();

	/** Minecraft yaw in degrees (0 = south, 90 = west, 180 = north, 270 = east). */
	float yaw();

	/** Dimension id such as {@code minecraft:overworld}. */
	String dimension();

	/** Total ticks of the dimension's clock; time of day is {@code % 24000}. -1 when unknown. */
	long clockTicks();

	boolean raining();

	boolean thundering();

	float health();

	float maxHealth();

	int food();

	/** Players currently in the tab list, excluding nobody. */
	List<Player> onlinePlayers();

	/** True when the server has the mod, so messages can be sent. */
	boolean serverHasMod();

	/** Sends a JSON packet to the server. Ignored when {@link #serverHasMod()} is false. */
	void send(String json);

	/** Folder for the phone's own files (notes, waypoints, settings). */
	Path dataDir();

	void playSound(Sound sound);

	/** Shows a notification outside the phone (used while the phone is closed). */
	void alert(String title, String body);

	/** Closes the phone screen. */
	void closePhone();

	/** Hides the phone, saves a screenshot, then reopens the phone. */
	void takePhoto(boolean selfie);

	/** Photo file names, newest first. */
	List<String> photos();

	/**
	 * Low-resolution preview of a photo as ARGB pixels ({@code w*h} entries), or null while it is
	 * still loading or when it cannot be read.
	 */
	int[] photoPixels(String name, int w, int h);

	boolean deletePhoto(String name);

	String clipboard();

	long nowMillis();
}
