package com.dynacrown.pocketphone.phone;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Reads and writes .wav files: the kind of sound file every program understands. The phone reads
 * the usual sorts (8, 16, 24 and 32 bits, and 32 bit floating point; any speed; any number of
 * channels, of which it keeps two) and writes the plainest one: 16 bits, one channel.
 */
public final class Wav {
	/** The longest sound the phone takes into memory: a quarter of an hour of CD sound. */
	public static final long MAX_SAMPLES = 15L * 60 * 48_000 * 2;

	private Wav() {
	}

	/** How long a .wav file plays, in milliseconds, read from its head alone; -1 when it is not one. */
	public static long millis(Path file) {
		try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
			Head h = head(ch);
			return h == null ? -1 : h.frames() * 1000L / h.rate;
		} catch (IOException | RuntimeException e) {
			return -1;
		}
	}

	private static final class Head {
		int format, channels, rate, bits;
		long dataAt, dataLen;

		long frames() {
			int frame = channels * (bits / 8);
			return frame <= 0 ? 0 : dataLen / frame;
		}
	}

	private static Head head(FileChannel ch) throws IOException {
		long size = ch.size();
		ByteBuffer b = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
		if (ch.read(b, 0) < 12) return null;
		b.flip();
		if (b.getInt() != 0x46464952) return null; // "RIFF"
		b.getInt();
		if (b.getInt() != 0x45564157) return null; // "WAVE"
		Head h = new Head();
		long at = 12;
		boolean fmt = false;
		ByteBuffer c = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
		while (at + 8 <= size) {
			c.clear();
			if (ch.read(c, at) < 8) break;
			c.flip();
			int id = c.getInt();
			long len = c.getInt() & 0xFFFFFFFFL;
			at += 8;
			if (id == 0x20746D66) { // "fmt "
				ByteBuffer f = ByteBuffer.allocate((int) Math.min(len, 40)).order(ByteOrder.LITTLE_ENDIAN);
				ch.read(f, at);
				f.flip();
				if (f.remaining() < 16) return null;
				h.format = f.getShort() & 0xFFFF;
				h.channels = f.getShort() & 0xFFFF;
				h.rate = f.getInt();
				f.getInt();
				f.getShort();
				h.bits = f.getShort() & 0xFFFF;
				// "Extensible": the real format stands further on.
				if (h.format == 0xFFFE && f.remaining() >= 10) {
					f.getShort();
					f.getShort();
					f.getInt();
					h.format = f.getShort() & 0xFFFF;
				}
				fmt = true;
			} else if (id == 0x61746164) { // "data"
				if (!fmt) return null;
				h.dataAt = at;
				// Programs that write while recording leave the length open.
				h.dataLen = Math.min(len, size - at);
				break;
			}
			at += len + (len & 1);
		}
		if (!fmt || h.dataAt == 0 || h.channels < 1 || h.channels > 16 || h.rate < 4000 || h.rate > 384_000) return null;
		boolean whole = h.format == 1 && (h.bits == 8 || h.bits == 16 || h.bits == 24 || h.bits == 32);
		boolean floating = h.format == 3 && h.bits == 32;
		return whole || floating ? h : null;
	}

	/** The sound of a .wav file. */
	public static Host.Pcm read(Path file) throws IOException {
		try (FileChannel ch = FileChannel.open(file, StandardOpenOption.READ)) {
			Head h = head(ch);
			if (h == null) throw new IOException("not a .wav file the phone can read");
			int keep = Math.min(2, h.channels);
			long frames = h.frames();
			if (frames * keep > MAX_SAMPLES) throw new IOException("too long: the phone plays up to a quarter of an hour");
			short[] out = new short[(int) (frames * keep)];
			int bytes = h.bits / 8, frame = bytes * h.channels;
			ByteBuffer buf = ByteBuffer.allocate(frame * 4096).order(ByteOrder.LITTLE_ENDIAN);
			long at = h.dataAt;
			int n = 0;
			for (long done = 0; done < frames;) {
				buf.clear();
				int want = (int) Math.min(4096, frames - done);
				buf.limit(want * frame);
				while (buf.hasRemaining()) {
					int got = ch.read(buf, at);
					if (got <= 0) break;
					at += got;
				}
				buf.flip();
				int have = buf.remaining() / frame;
				if (have == 0) break;
				for (int i = 0; i < have; i++) {
					for (int c = 0; c < h.channels; c++) {
						int v;
						if (h.format == 3) {
							v = Math.round(Math.max(-1f, Math.min(1f, buf.getFloat())) * 32767f);
						} else if (bytes == 1) {
							v = ((buf.get() & 255) - 128) << 8;
						} else if (bytes == 2) {
							v = buf.getShort();
						} else if (bytes == 3) {
							buf.get();
							v = buf.getShort();
						} else {
							v = buf.getInt() >> 16;
						}
						if (c < keep) out[n++] = (short) v;
					}
				}
				done += have;
			}
			return new Host.Pcm(n == out.length ? out : java.util.Arrays.copyOf(out, n), h.rate, keep);
		}
	}

	/** Writes sound of one channel to a .wav file. */
	public static void write(Path file, short[] pcm, int n, int rate) throws IOException {
		try (Writer w = new Writer(file, rate)) {
			w.add(pcm, 0, n);
		}
	}

	/** A .wav file that grows while sound comes in: one channel, 16 bits. The head is put right when it is closed. */
	public static final class Writer implements AutoCloseable {
		private final RandomAccessFile file;
		private final int rate;
		private long samples;
		private byte[] bytes = new byte[0];

		public Writer(Path path, int rate) throws IOException {
			Files.createDirectories(path.getParent());
			this.file = new RandomAccessFile(path.toFile(), "rw");
			this.rate = rate;
			file.setLength(0);
			head();
		}

		private void head() throws IOException {
			long data = samples * 2;
			ByteBuffer b = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
			b.putInt(0x46464952).putInt((int) (36 + data)).putInt(0x45564157);
			b.putInt(0x20746D66).putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16);
			b.putInt(0x61746164).putInt((int) data);
			file.seek(0);
			file.write(b.array());
		}

		public void add(short[] pcm, int at, int n) throws IOException {
			if (n <= 0) return;
			if (bytes.length < n * 2) bytes = new byte[n * 2];
			for (int i = 0; i < n; i++) {
				bytes[i * 2] = (byte) pcm[at + i];
				bytes[i * 2 + 1] = (byte) (pcm[at + i] >> 8);
			}
			file.seek(44 + samples * 2);
			file.write(bytes, 0, n * 2);
			samples += n;
		}

		public long samples() {
			return samples;
		}

		@Override
		public void close() throws IOException {
			try {
				head();
			} finally {
				file.close();
			}
		}
	}
}
