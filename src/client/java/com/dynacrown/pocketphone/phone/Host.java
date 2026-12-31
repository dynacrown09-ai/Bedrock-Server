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

	/**
	 * A creature near the player. {@code type} is the entity id such as {@code minecraft:creeper},
	 * {@code name} is what the game calls it ("Creeper"), {@code hostile} is true for monsters.
	 */
	record Mob(String type, String name, double x, double y, double z, boolean hostile) {
		public double distance(double px, double py, double pz) {
			double dx = x - px, dy = y - py, dz = z - pz;
			return Math.sqrt(dx * dx + dy * dy + dz * dz);
		}
	}

	/** A phone close by: its owner, and how far away in blocks. */
	record Nearby(String id, String name, double distance) {
	}

	/** The players within {@code radius} blocks, nearest first; what Bluetooth can see. */
	default List<Nearby> nearbyPhones(double radius) {
		return List.of();
	}

	/** A photo as a PNG file, for sending it to another phone; null when it cannot be read. */
	default byte[] photoData(String name) {
		return null;
	}

	/** Adds a PNG picture that came from another phone to the photos. The new name, or null when it is no picture. */
	default String savePhoto(String from, byte[] png) {
		return null;
	}

	enum Sound { CLICK, NOTIFY, SHUTTER, ERROR, ALARM, RING, DIAL }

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

	/** What is written on the key that shows a video call or a game as large as the window. */
	default String fillKey() {
		return "S";
	}

	/**
	 * What is written on one of the keys that work while the phone is in the pocket:
	 * {@link Key#Y} answers a call, {@link Key#U} hangs up, {@link Key#M} mutes, {@link Key#J}
	 * starts and stops the voice recorder. The game lets the player give them other keys.
	 */
	default String keyName(Key key) {
		return key == Key.S ? fillKey() : key.name();
	}

	/**
	 * Keeps what the camera sees as a photo: the world without the phone in front of it. Where the
	 * game cannot hand out such a picture while the phone is shown, the phone steps aside for a
	 * moment and comes back.
	 */
	void takePhoto(boolean selfie);

	/** True for a photo that lies on its side, as photos were before the camera filled the screen. */
	default boolean photoWide(String name) {
		return false;
	}

	/** Photo file names, newest first. */
	List<String> photos();

	/**
	 * Low-resolution preview of a photo as ARGB pixels ({@code w*h} entries), or null while it is
	 * still loading or when it cannot be read.
	 */
	int[] photoPixels(String name, int w, int h);

	boolean deletePhoto(String name);

	/**
	 * What the player is looking at right now, without the phone in the picture, as {@code w*h}
	 * ARGB pixels; with {@code selfie} the view back at the player. Null when there is no picture
	 * (yet). The camera asks every tick while it is open, for its viewfinder and for videos; the
	 * picture is as the world is at that moment.
	 */
	int[] viewPixels(int w, int h, boolean selfie);

	/**
	 * The player's own face as it is on their skin: 8 by 8 pixels, 0xRRGGBB, the hat layer laid
	 * over it. Null when it is not known (yet). Dyna Cloud hands it to the other phones.
	 */
	/**
	 * A call has begun, changed or ended. {@code peerId} is the player we are talking to, or null
	 * when no call is on; {@code muted} is true while our own microphone is to stay silent.
	 * The phone carries pictures and sound of a call itself; this only tells the game, in case
	 * it wants to show or do something of its own.
	 */
	default void voice(String peerId, boolean muted) {
	}

	/**
	 * Switches the computer's microphone on (a call has begun) or off (it is over). True when
	 * it is on. A game hands this to {@link PhoneAudio#mic}.
	 */
	default boolean mic(boolean on) {
		return false;
	}

	/**
	 * What the microphone heard since the last call: at most {@code max} samples into
	 * {@code buf} from {@code at}; {@link Voice#RATE} samples a second, one channel. Returns how
	 * many. Never waits.
	 */
	default int micRead(short[] buf, int at, int max) {
		return 0;
	}

	/** Plays {@code n} samples of the same kind, after those given before. Never waits. */
	default void speaker(short[] pcm, int n) {
	}

	/**
	 * A way out for sound of any speed, for music and recordings. Unlike {@link #speaker}, which is
	 * made for talk and throws away what comes too early, a line takes what it has room for and says
	 * how much that was, so that nothing of a song is lost.
	 */
	interface Line {
		/** Takes up to {@code n} samples from {@code at} (left and right in turn when there are two channels); says how many it took. Never waits. */
		int write(short[] pcm, int at, int n);

		/** Samples taken that have not been heard yet. */
		int waiting();

		/** Forgets what has not been heard yet. */
		void flush();

		void close();
	}

	/** Opens a line for sound of {@code rate} samples a second in one or two channels; null when this computer has no speaker for it. */
	default Line line(int rate, int channels) {
		return null;
	}

	/**
	 * True when sound has to be handed to a {@link Line} by a thread of its own, as in the game,
	 * whose ticks may stall; false when the ticks themselves are the clock, as in the preview.
	 */
	default boolean soundThread() {
		return false;
	}

	/** Sound as numbers: {@code data} holds left and right in turn when {@code channels} is 2. */
	record Pcm(short[] data, int rate, int channels) {
	}

	/** Reads an Ogg Vorbis file; null when this host cannot (the phone reads .wav files itself). */
	default Pcm decodeOgg(java.nio.file.Path file) throws java.io.IOException {
		return null;
	}

	/** Takes the phone out, as a press of its key does. Hosts that cannot may ignore it. */
	default void openPhone() {
	}

	/** Shows a folder in the computer's file manager. False when that is not possible here. */
	default boolean openFolder(java.nio.file.Path dir) {
		return false;
	}

	default int[] skinFace() {
		return null;
	}

	String clipboard();

	/** Puts text on the computer's clipboard. Hosts without one may ignore it. */
	default void copyToClipboard(String text) {
	}

	/**
	 * Living creatures other than players that the game currently knows about within
	 * {@code radius} blocks of the player. Never null.
	 */
	List<Mob> nearbyMobs(double radius);

	/** Light from torches, lava and the like at the player's feet, 0 to 15; -1 when unknown. */
	int blockLight();

	/** Light from the sky at the player's feet, 0 to 15, not dimmed by night or weather; -1 when unknown. */
	int skyLight();

	/** Name of the biome the player stands in, such as "Plains"; empty when unknown. */
	String biome();

	long nowMillis();
}
