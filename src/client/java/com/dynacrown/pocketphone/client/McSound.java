package com.dynacrown.pocketphone.client;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Locale;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Wav;

import org.lwjgl.stb.STBVorbis;
import org.lwjgl.stb.STBVorbisAlloc;
import org.lwjgl.stb.STBVorbisInfo;
import org.lwjgl.system.MemoryUtil;

/**
 * Music and recordings in the game: a way out to the computer's speaker for sound of any speed, and
 * the reading of .ogg files. The speaker is the one that comes with Java, as for calls; the .ogg
 * reader is the one the game itself brings along for its own sounds.
 */
final class McSound {
	/** The largest .ogg read. A quarter of an hour, the most the phone plays, is well under this at any quality. */
	private static final long OGG_MAX_BYTES = 64L * 1024 * 1024;
	/** Samples for each channel unpacked at a time. */
	private static final int CHUNK = 8192;
	/** Sound the line holds at most, in milliseconds: short, so that pause and the volume answer at once. */
	private static final int HOLD_MS = 250;
	/** Speeds every sound card plays, tried when it will not play the file's own. */
	private static final int[] COMMON = {48000, 44100};

	private McSound() {
	}

	/** Opens a line; null when this computer plays no sound. */
	static Host.Line line(int rate, int channels) {
		if (rate < 4000 || rate > 192000 || channels < 1 || channels > 2) return null;
		int[] speeds = {rate, COMMON[0], COMMON[1]};
		for (int speed : speeds) {
			try {
				AudioFormat f = new AudioFormat(speed, 16, channels, true, false);
				SourceDataLine line = (SourceDataLine) AudioSystem.getLine(new DataLine.Info(SourceDataLine.class, f));
				int frame = 2 * channels;
				line.open(f, Math.max(1024, speed * HOLD_MS / 1000) * frame);
				line.start();
				return new Out(line, rate, speed, channels);
			} catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
				// Not at this speed, or no speaker at all, or not allowed.
			}
		}
		return null;
	}

	/** A line of the computer's speaker. When the card plays another speed than the sound has, the sound is stretched to it on the way. */
	private static final class Out implements Host.Line {
		private final SourceDataLine line;
		private final int channels;
		/** Samples of the sound for each sample the card plays: 1 when the speeds are the same. */
		private final double step;
		private final boolean stretch;
		/** While stretching: the sample before the one being read, for each channel, and how far between the two the card is. */
		private final int[] before = new int[2];
		private double phase = 1;
		private byte[] bytes = new byte[0];
		private boolean closed;

		Out(SourceDataLine line, int rate, int speed, int channels) {
			this.line = line;
			this.channels = channels;
			this.step = rate / (double) speed;
			this.stretch = rate != speed;
		}

		@Override
		public synchronized int write(short[] pcm, int at, int n) {
			if (closed || pcm == null || n <= 0) return 0;
			int frame = 2 * channels;
			int room = line.available() / frame;
			int frames = Math.min(n, pcm.length - at) / channels;
			if (room <= 0 || frames <= 0) return 0;
			int take, made = 0;
			if (!stretch) {
				take = Math.min(frames, room);
				if (bytes.length < take * frame) bytes = new byte[take * frame];
				for (int i = 0, o = 0; i < take * channels; i++) {
					short s = pcm[at + i];
					bytes[o++] = (byte) s;
					bytes[o++] = (byte) (s >> 8);
				}
				made = take;
			} else {
				// Every sample taken makes about 1/step for the card; one is kept back so that there is always room.
				take = Math.min(frames, (int) ((room - 1) * step));
				if (take <= 0) return 0;
				if (bytes.length < room * frame) bytes = new byte[room * frame];
				int o = 0;
				for (int i = 0; i < take; i++) {
					while (phase < 1 && made < room) {
						for (int c = 0; c < channels; c++) {
							int now = pcm[at + i * channels + c];
							int s = (int) Math.round(before[c] + (now - before[c]) * phase);
							bytes[o++] = (byte) s;
							bytes[o++] = (byte) (s >> 8);
						}
						made++;
						phase += step;
					}
					phase -= 1;
					for (int c = 0; c < channels; c++) before[c] = pcm[at + i * channels + c];
				}
			}
			if (made > 0) line.write(bytes, 0, made * frame);
			return take * channels;
		}

		@Override
		public synchronized int waiting() {
			if (closed) return 0;
			int frames = (line.getBufferSize() - line.available()) / (2 * channels);
			return (int) (frames * step) * channels;
		}

		@Override
		public synchronized void flush() {
			if (closed) return;
			// Stopped first: a line that still runs may play a crumb of what was thrown away.
			line.stop();
			line.flush();
			line.start();
			phase = 1;
			before[0] = before[1] = 0;
		}

		@Override
		public synchronized void close() {
			if (closed) return;
			closed = true;
			try {
				line.stop();
				line.flush();
			} finally {
				line.close();
			}
		}
	}

	/**
	 * Reads an Ogg Vorbis file whole. The file is handed over as bytes, not by its name: names with
	 * letters outside English do not reach the reader intact on every computer. Sound with more than
	 * two channels is mixed down to two by the reader.
	 */
	static Host.Pcm ogg(Path file) throws IOException {
		ByteBuffer packed = null, room = null;
		IntBuffer error = null;
		STBVorbisInfo info = null;
		long reader = 0;
		try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
			long size = ch.size();
			if (size <= 0) throw new IOException("nothing in it");
			if (size > OGG_MAX_BYTES) throw new IOException("too large for the phone");
			packed = MemoryUtil.memAlloc((int) size);
			while (packed.hasRemaining()) {
				if (ch.read(packed) < 0) break;
			}
			packed.flip();
			error = MemoryUtil.memAllocInt(1);
			reader = STBVorbis.stb_vorbis_open_memory(packed, error, (STBVorbisAlloc) null);
			if (reader == 0) throw new IOException("not an Ogg Vorbis file");
			info = STBVorbisInfo.malloc();
			STBVorbis.stb_vorbis_get_info(reader, info);
			int c = info.channels(), r = info.sample_rate();
			if (c < 1 || r < 4000 || r > 192000) throw new IOException(String.format(Locale.ROOT, "a kind of sound the phone does not play (%d channels, %d Hz)", c, r));
			int keep = Math.min(c, 2);
			// How long it is stands in the file; a file that does not say is read until it ends or is too long.
			long frames = STBVorbis.stb_vorbis_stream_length_in_samples(reader) & 0xFFFFFFFFL;
			if (frames * keep > Wav.MAX_SAMPLES) throw new IOException("too long: the phone plays up to a quarter of an hour");
			short[] data = new short[(int) Math.max(frames * keep, CHUNK * keep)];
			int n = 0;
			room = MemoryUtil.memAlloc(CHUNK * keep * 2);
			ShortBuffer part = room.asShortBuffer();
			while (true) {
				part.clear();
				int got = STBVorbis.stb_vorbis_get_samples_short_interleaved(reader, keep, part) * keep;
				if (got <= 0) break;
				if (n + got > Wav.MAX_SAMPLES) throw new IOException("too long: the phone plays up to a quarter of an hour");
				if (n + got > data.length) data = Arrays.copyOf(data, (int) Math.min(Wav.MAX_SAMPLES, Math.max((long) n + got, data.length * 2L)));
				part.get(0, data, n, got);
				n += got;
			}
			if (n == 0) throw new IOException("nothing in it");
			return new Host.Pcm(n == data.length ? data : Arrays.copyOf(data, n), r, keep);
		} finally {
			if (reader != 0) STBVorbis.stb_vorbis_close(reader);
			if (info != null) info.free();
			if (error != null) MemoryUtil.memFree(error);
			if (room != null) MemoryUtil.memFree(room);
			if (packed != null) MemoryUtil.memFree(packed);
		}
	}

	/** Shows a folder in the computer's file manager, the way the game opens its own folders. */
	static boolean openFolder(Path dir) {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		String path = dir.toAbsolutePath().toString();
		String[] cmd;
		if (os.contains("win")) cmd = new String[] {"explorer.exe", path};
		else if (os.contains("mac")) cmd = new String[] {"open", path};
		else cmd = new String[] {"xdg-open", path};
		try {
			Process p = new ProcessBuilder(cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
			p.getOutputStream().close();
			return true;
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}
}
