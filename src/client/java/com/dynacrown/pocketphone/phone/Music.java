package com.dynacrown.pocketphone.phone;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.Stream;

/**
 * Music: the player's own songs. They are the .ogg and .wav files in the folder {@code music}
 * of the phone's folder ({@code .minecraft/pocketphone/music}); the mod brings none. A song plays
 * on with the phone in the pocket, and only its owner hears it, unless they are live in
 * DynaStream: then the viewers hear it too.
 */
public final class Music {
	public static final class Song {
		public Path file;
		/** As shown: the file's name without its ending; split at " - " into artist and title when it has one. */
		public String title = "", artist = "";
		/** Milliseconds; -1 until it is known (a .wav says at once, an .ogg when it has been played). */
		public long millis = -1;
		public boolean failed;
	}

	public static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;

	private final Phone phone;
	private final Host host;
	public final Deck deck;
	private final List<Song> songs = new ArrayList<>();
	private boolean scanned;
	private int current = -1;
	private boolean shuffle;
	private int repeat = REPEAT_ALL;
	private final Random random = new Random();
	/** Songs that could not be played one after the other: after a whole round of them, the player stops trying. */
	private int failedInARow;
	/** Which way the list was last stepped through: a song that cannot be played is passed over the same way. */
	private int lastBy = 1;
	/** Shuffle: the songs that have not had their turn yet in this round. */
	private final List<Integer> bag = new ArrayList<>();

	Music(Phone phone) {
		this.phone = phone;
		this.host = phone.host;
		this.deck = new Deck(host);
		deck.onEnd(this::ended);
	}

	/** The folder the songs are in. */
	public Path dir() {
		return host.dataDir().resolve("music");
	}

	/** The folder as a player reads it. */
	public String dirText() {
		return ".minecraft/pocketphone/music";
	}

	public static boolean isSong(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		return n.endsWith(".ogg") || n.endsWith(".wav");
	}

	/** Looks into the folder again. The song that plays stays the current one. */
	public void scan() {
		scanned = true;
		Path playing = current >= 0 && current < songs.size() ? songs.get(current).file : null;
		List<Song> old = new ArrayList<>(songs);
		songs.clear();
		try {
			Files.createDirectories(dir());
			try (Stream<Path> files = Files.list(dir())) {
				files.filter(Files::isRegularFile).filter(p -> isSong(p.getFileName().toString()))
						.sorted((a, b) -> a.getFileName().toString().compareToIgnoreCase(b.getFileName().toString())).limit(500).forEach(p -> {
							Song s = null;
							for (Song o : old) {
								if (o.file.equals(p)) s = o;
							}
							if (s == null) {
								s = new Song();
								s.file = p;
								String name = p.getFileName().toString();
								name = name.substring(0, name.length() - 4).replace('_', ' ').trim();
								int cut = name.indexOf(" - ");
								if (cut > 0 && cut + 3 < name.length()) {
									s.artist = name.substring(0, cut).trim();
									s.title = name.substring(cut + 3).trim();
								} else {
									s.title = name;
								}
								if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".wav")) s.millis = Wav.millis(p);
							}
							songs.add(s);
						});
			}
		} catch (IOException | RuntimeException e) {
			// No folder: no songs.
		}
		current = -1;
		bag.clear();
		roundDone = false;
		for (int i = 0; i < songs.size(); i++) {
			if (songs.get(i).file.equals(playing)) current = i;
		}
		if (current < 0 && playing != null) deck.close();
	}

	public List<Song> songs() {
		if (!scanned) scan();
		return songs;
	}

	/** The song that is loaded, playing or not; null when none is. */
	public Song current() {
		return current >= 0 && current < songs.size() ? songs.get(current) : null;
	}

	public int currentIndex() {
		return current;
	}

	public boolean playing() {
		return deck.playing() || (current() != null && deck.state() == Deck.State.LOADING);
	}

	public boolean shuffle() {
		return shuffle;
	}

	private boolean roundDone;

	public void shuffle(boolean on) {
		bag.clear();
		roundDone = false;
		shuffle = on;
	}

	public int repeat() {
		return repeat;
	}

	public void repeat(int mode) {
		repeat = Math.floorMod(mode, 3);
	}

	/** Plays the song with this place in the list, from its start. */
	public void play(int index) {
		if (!scanned) scan();
		if (index < 0 || index >= songs.size()) return;
		// One sound at a time: a recording that plays stops.
		phone.recorder.silence();
		current = index;
		Song s = songs.get(index);
		s.failed = false;
		deck.load(s.file, true, 0);
	}

	/** Play or pause; with nothing loaded, the first song. */
	public void toggle() {
		if (current() == null) {
			if (!songs().isEmpty()) play(shuffle ? random.nextInt(songs.size()) : 0);
			return;
		}
		if (deck.playing()) {
			deck.pause();
		} else if (deck.state() == Deck.State.READY) {
			phone.recorder.silence();
			deck.play();
		} else if (deck.state() != Deck.State.LOADING) {
			play(current);
		}
	}

	public void pause() {
		if (deck.playing()) deck.pause();
	}

	public void next() {
		step(1, true);
	}

	/** The song before; or, more than three seconds into a song, its start. */
	public void previous() {
		if (deck.positionMs() > 3000) {
			deck.seek(0);
			return;
		}
		step(-1, true);
	}

	private void step(int by, boolean asked) {
		if (songs().isEmpty()) return;
		int n = songs.size();
		int to;
		lastBy = by < 0 ? -1 : 1;
		if (shuffle && n > 1) {
			// Every song has its turn before one comes again.
			bag.remove((Integer) current);
			bag.removeIf(i -> i >= n || songs.get(i).failed);
			if (bag.isEmpty()) {
				// Once round, and no repeat: the music stops by itself there.
				if (roundDone && !asked && repeat == REPEAT_OFF) {
					roundDone = false;
					deck.seek(0);
					return;
				}
				for (int i = 0; i < n; i++) {
					if (!songs.get(i).failed) bag.add(i);
				}
				// The song that plays when shuffling begins has had its turn.
				if (!roundDone) bag.remove((Integer) current);
				roundDone = true;
			}
			if (bag.isEmpty()) {
				to = current;
			} else {
				int pick = random.nextInt(bag.size());
				// Not the same song twice in a row where there is another.
				if (bag.size() > 1 && bag.get(pick) == current) pick = (pick + 1) % bag.size();
				to = bag.remove(pick);
			}
		} else {
			to = current + by;
			if (to >= n || to < 0) {
				// The end of the list: around again when asked for or told to repeat, else the music stops.
				if (!asked && repeat == REPEAT_OFF) {
					deck.seek(0);
					return;
				}
				to = Math.floorMod(to, n);
			}
		}
		play(to);
	}

	private void ended() {
		failedInARow = 0;
		if (repeat == REPEAT_ONE && current() != null) {
			deck.seek(0);
			deck.play();
			return;
		}
		step(1, false);
	}

	/** Once a tick: the sound is handed on, and what became known about the song is written down. */
	void tick() {
		deck.tick();
		Song s = current();
		if (s == null) return;
		Deck.State st = deck.state();
		if (st == Deck.State.READY) {
			s.millis = deck.lengthMs();
			failedInARow = 0;
		} else if (st == Deck.State.FAILED && !s.failed) {
			s.failed = true;
			phone.toast("Cannot play: " + deck.problem());
			// On to one that can be played, but not round and round a folder of broken files.
			if (++failedInARow < songs.size()) step(lastBy, false);
		}
	}

	/** The phone leaves the world. */
	void stop() {
		deck.close();
		current = -1;
	}
}
