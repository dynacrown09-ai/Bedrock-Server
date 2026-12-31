package com.dynacrown.pocketphone.phone;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * The Voice Recorder: what the microphone hears, kept as .wav files in the folder
 * {@code recordings} of the phone's folder. They are ordinary sound files: any program plays
 * them, and copied into the {@code music} folder they are songs.
 */
public final class Recorder {
	public static final class Take {
		public Path file;
		public String name = "";
		public long millis;
		public long made;
	}

	/** The longest recording: ten minutes. */
	public static final int MAX_SECONDS = 600;
	public static final int NAME_MAX = 28;
	/** How many steps of loudness the screen keeps while recording. */
	public static final int SHAPE = 96;

	private final Phone phone;
	private final Host host;
	/** Plays recordings. */
	public final Deck deck;
	private final List<Take> takes = new ArrayList<>();
	private boolean scanned;
	private Wav.Writer writer;
	private Path writing;
	private final short[] buf = new short[Voice.RATE / 2];
	private final float[] shape = new float[SHAPE];
	private int shapeAt;
	private float level;
	private Path playing;

	Recorder(Phone phone) {
		this.phone = phone;
		this.host = phone.host;
		this.deck = new Deck(host);
	}

	public Path dir() {
		return host.dataDir().resolve("recordings");
	}

	public String dirText() {
		return ".minecraft/pocketphone/recordings";
	}

	public boolean recording() {
		return writer != null;
	}

	/** Milliseconds recorded so far. */
	public long recordedMs() {
		return writer == null ? 0 : writer.samples() * 1000L / Voice.RATE;
	}

	/** How loud the microphone is right now, 0 to 1. */
	public float level() {
		return level;
	}

	/** The last {@link #SHAPE} steps of loudness, oldest first. */
	public float[] shape() {
		float[] out = new float[SHAPE];
		for (int i = 0; i < SHAPE; i++) out[i] = shape[(shapeAt + i) % SHAPE];
		return out;
	}

	/** Starts recording. Says why not when it cannot; null when it has begun. */
	public String start() {
		if (writer != null) return null;
		if (phone.calls.showing()) return "Not during a call";
		if (phone.live.live()) return "Not while you are live";
		silence();
		phone.music.pause();
		if (!host.mic(true)) return "No microphone found";
		Path dir = dir();
		// "Recording 7": short enough to be read in the list; when it was made stands under it.
		int number = 1;
		for (Take t : takes()) {
			if (t.name.startsWith("Recording ")) {
				try {
					number = Math.max(number, Integer.parseInt(t.name.substring(10).trim()) + 1);
				} catch (NumberFormatException e) {
					// A name of the player's own.
				}
			}
		}
		Path file = dir.resolve("Recording " + number + ".wav");
		while (Files.exists(file)) file = dir.resolve("Recording " + ++number + ".wav");
		try {
			writer = new Wav.Writer(file, Voice.RATE);
			writing = file;
		} catch (IOException | RuntimeException e) {
			host.mic(false);
			writer = null;
			return "The recording could not be saved";
		}
		java.util.Arrays.fill(shape, 0);
		shapeAt = 0;
		level = 0;
		return null;
	}

	/** Stops and keeps the recording. The take that was made, or null when nothing was recorded. */
	public Take stop() {
		if (writer == null) return null;
		Wav.Writer w = writer;
		Path file = writing;
		writer = null;
		writing = null;
		level = 0;
		// A call that began meanwhile has the microphone now.
		if (!phone.calls.showing()) host.mic(false);
		boolean empty = w.samples() < Voice.RATE / 5;
		try {
			w.close();
		} catch (IOException e) {
			empty = true;
		}
		if (empty) {
			try {
				Files.deleteIfExists(file);
			} catch (IOException e) {
				// It stays, empty.
			}
			scan();
			return null;
		}
		scan();
		for (Take t : takes) {
			if (t.file.equals(file)) return t;
		}
		return null;
	}

	/** In the phone when it is out; over the game when it is in the pocket. */
	private void say(String text) {
		if (phone.visible()) phone.toast(text);
		else host.alert("Voice Recorder", text);
	}

	void tick() {
		deck.tick();
		if (writer == null) {
			level = 0;
			return;
		}
		// A call takes the microphone: what was recorded so far is kept.
		if (phone.calls.showing()) {
			stop();
			say("Recording saved");
			return;
		}
		float peak = 0;
		try {
			while (true) {
				int got = host.micRead(buf, 0, buf.length);
				if (got <= 0) break;
				writer.add(buf, 0, got);
				for (int i = 0; i < got; i++) peak = Math.max(peak, Math.abs(buf[i]) / 32768f);
				if (got < buf.length) break;
			}
		} catch (IOException e) {
			stop();
			say("The disk is full: recording stopped");
			return;
		}
		level = Math.max(level * 0.6f, peak);
		shape[shapeAt] = peak;
		shapeAt = (shapeAt + 1) % SHAPE;
		if (writer.samples() >= (long) MAX_SECONDS * Voice.RATE) {
			stop();
			say("Recording saved: ten minutes is the most");
		}
	}

	public void scan() {
		scanned = true;
		takes.clear();
		try (Stream<Path> files = Files.list(dir())) {
			files.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".wav"))
					.filter(p -> !p.equals(writing)).forEach(p -> {
						Take t = new Take();
						t.file = p;
						String n = p.getFileName().toString();
						t.name = n.substring(0, n.length() - 4);
						t.millis = Math.max(0, Wav.millis(p));
						try {
							t.made = Files.getLastModifiedTime(p).toMillis();
						} catch (IOException e) {
							t.made = 0;
						}
						takes.add(t);
					});
		} catch (IOException | RuntimeException e) {
			// No folder yet: no recordings.
		}
		// Newest first; by name where the clock does not tell them apart.
		takes.sort((a, b) -> a.made != b.made ? Long.compare(b.made, a.made) : b.name.compareTo(a.name));
		while (takes.size() > 300) takes.remove(takes.size() - 1);
	}

	public List<Take> takes() {
		if (!scanned) scan();
		return takes;
	}

	// ---------------------------------------------------------------- listening

	/** The recording that is loaded for listening, or null. */
	public Path playing() {
		return playing;
	}

	public boolean sounding() {
		return playing != null && deck.playing();
	}

	/** Plays a recording, or pauses it when it is the one playing. */
	public void play(Take t) {
		if (recording()) return;
		if (t.file.equals(playing) && deck.state() == Deck.State.READY) {
			if (deck.playing()) deck.pause();
			else deck.play();
			return;
		}
		phone.music.pause();
		playing = t.file;
		deck.load(t.file, true, 0);
	}

	/** Stops whatever recording is playing. */
	public void silence() {
		if (playing == null) return;
		playing = null;
		deck.close();
	}

	public boolean delete(Take t) {
		if (t.file.equals(playing)) silence();
		try {
			Files.deleteIfExists(t.file);
		} catch (IOException e) {
			return false;
		}
		scan();
		return true;
	}

	/** A name a file can have: no slashes, no dots at the start, not too long. Empty when nothing is left. */
	public static String cleanName(String name) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < name.length() && b.length() < NAME_MAX; i++) {
			char c = name.charAt(i);
			if (c < 32 || "\\/:*?\"<>|".indexOf(c) >= 0) continue;
			// What was taken out leaves no double space behind.
			if (c == ' ' && (b.length() == 0 || b.charAt(b.length() - 1) == ' ')) continue;
			b.append(c);
		}
		String s = b.toString().trim();
		while (s.startsWith(".")) s = s.substring(1).trim();
		while (s.endsWith(".")) s = s.substring(0, s.length() - 1).trim();
		return s;
	}

	/** Gives a recording another name. Says why not when it cannot; null when done. */
	public String rename(Take t, String name) {
		String clean = cleanName(name);
		if (clean.isEmpty()) return "Give it a name";
		if (clean.equals(t.name)) return null;
		Path to = t.file.resolveSibling(clean + ".wav");
		if (Files.exists(to)) return "That name is taken";
		boolean was = t.file.equals(playing);
		if (was) silence();
		try {
			Files.move(t.file, to);
		} catch (IOException | RuntimeException e) {
			return "Could not be renamed";
		}
		scan();
		return null;
	}

	/** The phone leaves the world: a recording that runs is kept. */
	void stop(boolean leaving) {
		if (writer != null) stop();
		silence();
	}
}
