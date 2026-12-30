package com.dynacrown.pocketphone.phone;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Plays one sound file: a song in Music, a recording in the Voice Recorder. It reads the file
 * into memory (the phone reads .wav itself and asks the {@link Host} for .ogg), and hands it to a
 * {@link Host.Line} piece by piece. In the game a small thread of its own does the handing, so a
 * song does not stutter when the game does; in the preview the ticks do it.
 *
 * <p>Whoever wants to hear along, as a live stream does, listens at the {@link #tap}: what is
 * played comes out there once more, in the speed and the one channel that voices travel in.
 */
public final class Deck {
	public enum State {
		EMPTY, LOADING, READY, FAILED
	}

	/** Sound handed over at most this far ahead of what is heard, in milliseconds. */
	private static final int AHEAD_MS = 250;
	private static final int TAP_MAX = Voice.RATE;

	private final Host host;
	private State state = State.EMPTY;
	private Path file;
	private String problem = "";
	private Host.Pcm pcm;
	/** The next sample to hand over. */
	private int at;
	private boolean playing;
	private Host.Line line;
	private float volume = 1;
	private float level;
	private boolean ended;
	private Runnable onEnd;
	private Thread thread;
	private long loadId;
	private short[] scaled = new short[0];
	// The tap.
	private boolean tapOn;
	private final short[] tap = new short[TAP_MAX];
	private int tapHave;
	private int tapPhase;
	private long tapSum;
	private int tapCount;
	private short tapLast;

	public Deck(Host host) {
		this.host = host;
	}

	public synchronized State state() {
		return state;
	}

	public synchronized Path file() {
		return file;
	}

	/** Why the file could not be played; empty when it could. */
	public synchronized String problem() {
		return problem;
	}

	public synchronized boolean playing() {
		return playing;
	}

	/** Called on the game's thread, from {@link #tick}, when the sound has played to its end. */
	public synchronized void onEnd(Runnable r) {
		onEnd = r;
	}

	public synchronized long lengthMs() {
		return pcm == null ? 0 : (long) (pcm.data().length / pcm.channels()) * 1000L / pcm.rate();
	}

	/** Where the listener is, in milliseconds: what was handed over less what still waits in the line. */
	public synchronized long positionMs() {
		if (pcm == null) return 0;
		int heard = at - (line == null ? 0 : Math.min(at, line.waiting()));
		return (long) (heard / pcm.channels()) * 1000L / pcm.rate();
	}

	/** How loud it is right now, 0 to 1. */
	public synchronized float level() {
		return playing ? level : 0;
	}

	public synchronized float volume() {
		return volume;
	}

	public synchronized void volume(float v) {
		volume = Math.max(0, Math.min(1, v));
	}

	/** Loudness of the whole sound in {@code n} steps, 0 to 1 each, for a picture of it; null before it is read. */
	public synchronized float[] shape(int n) {
		if (pcm == null || n <= 0) return null;
		float[] out = new float[n];
		short[] d = pcm.data();
		int per = Math.max(1, d.length / n);
		// Not every sample: a picture does not need them all.
		int step = Math.max(1, per / 400);
		for (int i = 0; i < n; i++) {
			int peak = 0;
			int from = (int) ((long) i * d.length / n), to = Math.min(d.length, from + per);
			for (int k = from; k < to; k += step) peak = Math.max(peak, Math.abs(d[k]));
			out[i] = peak / 32768f;
		}
		return out;
	}

	/**
	 * Reads a file and, once it is read, plays it from {@code fromMs} if {@code thenPlay}. In the
	 * game the reading happens beside the game, so a long song does not make it stutter.
	 */
	public void load(Path path, boolean thenPlay, long fromMs) {
		long id;
		synchronized (this) {
			stopLine();
			playing = false;
			pcm = null;
			at = 0;
			ended = false;
			file = path;
			problem = "";
			state = State.LOADING;
			id = ++loadId;
		}
		Runnable work = () -> {
			Host.Pcm got = null;
			String why = "";
			try {
				got = read(host, path);
			} catch (IOException | RuntimeException e) {
				why = e.getMessage() == null ? "could not be read" : e.getMessage();
			} catch (OutOfMemoryError e) {
				why = "too large for the phone";
			}
			synchronized (this) {
				if (id != loadId) return;
				if (got == null || got.data().length == 0) {
					state = State.FAILED;
					problem = why.isEmpty() ? "nothing in it" : why;
					return;
				}
				pcm = got;
				state = State.READY;
				at = frameAt(fromMs);
				if (thenPlay) play();
			}
		};
		if (host.soundThread()) {
			Thread t = new Thread(work, "Pocket Phone reads a sound");
			t.setDaemon(true);
			t.start();
		} else {
			work.run();
		}
	}

	/** The sound of a file, by the ending of its name. */
	public static Host.Pcm read(Host host, Path path) throws IOException {
		String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
		if (name.endsWith(".wav")) return Wav.read(path);
		if (name.endsWith(".ogg")) {
			Host.Pcm p = host.decodeOgg(path);
			if (p == null) throw new IOException(".ogg files play in the game only");
			return p;
		}
		throw new IOException("not a .wav or .ogg file");
	}

	private int frameAt(long ms) {
		if (pcm == null) return 0;
		long frame = Math.max(0, ms) * pcm.rate() / 1000L;
		long max = pcm.data().length / pcm.channels();
		return (int) Math.min(frame, max) * pcm.channels();
	}

	public synchronized void play() {
		if (state != State.READY || playing) return;
		if (at >= pcm.data().length) at = 0;
		if (line == null) line = host.line(pcm.rate(), pcm.channels());
		ended = false;
		playing = true;
		if (host.soundThread() && (thread == null || !thread.isAlive())) {
			thread = new Thread(this::run, "Pocket Phone sound");
			thread.setDaemon(true);
			thread.start();
		}
	}

	public synchronized void pause() {
		if (!playing) return;
		// Back to what was heard: what waits in the line is thrown away and played again later.
		if (line != null) {
			at -= Math.min(at, line.waiting() / pcm.channels() * pcm.channels());
			line.flush();
		}
		playing = false;
		level = 0;
	}

	public synchronized void seek(long ms) {
		if (pcm == null) return;
		if (line != null) line.flush();
		at = frameAt(ms);
		ended = false;
	}

	/** Stops, lets go of the speaker and forgets the file. */
	public synchronized void close() {
		loadId++;
		stopLine();
		playing = false;
		pcm = null;
		file = null;
		at = 0;
		state = State.EMPTY;
		level = 0;
	}

	private void stopLine() {
		if (line != null) {
			try {
				line.flush();
				line.close();
			} catch (RuntimeException e) {
				// It was gone already.
			}
			line = null;
		}
	}

	private void run() {
		while (true) {
			synchronized (this) {
				if (!playing) {
					thread = null;
					return;
				}
				pump();
			}
			try {
				Thread.sleep(10);
			} catch (InterruptedException e) {
				return;
			}
		}
	}

	/** Once a tick, on the game's thread. */
	public void tick() {
		Runnable end = null;
		synchronized (this) {
			if (playing && !host.soundThread()) pump();
			if (ended) {
				ended = false;
				end = onEnd;
			}
		}
		if (end != null) end.run();
	}

	private void pump() {
		if (!playing || pcm == null) return;
		short[] d = pcm.data();
		int ch = pcm.channels();
		if (line == null) {
			// No speaker: the sound runs on in silence, at the speed of the ticks, so that the screen still moves.
			at = Math.min(d.length, at + pcm.rate() / 20 * ch);
		} else {
			int ahead = pcm.rate() * AHEAD_MS / 1000 * ch;
			int room = ahead - line.waiting();
			int n = Math.min(room, d.length - at) / ch * ch;
			if (n > 0) {
				if (scaled.length < n) scaled = new short[n];
				int peak = 0;
				for (int i = 0; i < n; i++) {
					int v = Math.round(d[at + i] * volume);
					scaled[i] = (short) v;
					peak = Math.max(peak, Math.abs((int) d[at + i]));
				}
				int took = line.write(scaled, 0, n) / ch * ch;
				if (took > 0) {
					level = Math.max(level * 0.6f, peak / 32768f);
					if (tapOn) tapFeed(d, at, took, ch, pcm.rate());
					at += took;
				}
			}
		}
		if (at >= d.length && (line == null || line.waiting() == 0)) {
			playing = false;
			level = 0;
			ended = true;
		}
	}

	// ---------------------------------------------------------------- the tap

	/** Switches listening along on or off. */
	public synchronized void tap(boolean on) {
		tapOn = on;
		tapHave = 0;
		tapPhase = 0;
		tapSum = 0;
		tapCount = 0;
	}

	/** What was played since the last call, as {@link Voice#RATE} samples a second in one channel: up to {@code max} into {@code out}. */
	public synchronized int tapRead(short[] out, int offset, int max) {
		int n = Math.min(max, tapHave);
		if (n <= 0) return 0;
		System.arraycopy(tap, 0, out, offset, n);
		System.arraycopy(tap, n, tap, 0, tapHave - n);
		tapHave -= n;
		return n;
	}

	private void tapFeed(short[] d, int from, int n, int ch, int rate) {
		for (int i = from; i < from + n; i += ch) {
			int v = ch == 2 ? (d[i] + d[i + 1]) / 2 : d[i];
			tapSum += Math.round(v * volume);
			tapCount++;
			tapPhase += Voice.RATE;
			while (tapPhase >= rate) {
				tapPhase -= rate;
				// A sound slower than voices gives the same sample more than once.
				short s = tapCount > 0 ? (short) (tapSum / tapCount) : tapLast;
				tapLast = s;
				tapSum = 0;
				tapCount = 0;
				if (tapHave == TAP_MAX) {
					// Nobody listened for a second: the oldest goes.
					System.arraycopy(tap, Voice.FRAME, tap, 0, TAP_MAX - Voice.FRAME);
					tapHave -= Voice.FRAME;
				}
				tap[tapHave++] = s;
			}
		}
	}
}
